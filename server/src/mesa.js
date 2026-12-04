// The one Durable Object: holds the tablet's socket while a notebook is open, relays Claude's
// tool calls to it and waits for the answer, keeps deliveries the tablet has not confirmed, and
// the link (vinculo.js). The socket hibernates: while nothing happens the object is not
// running, and the tablet's "ping" is answered by Cloudflare without waking it.
//
// Tablet protocol (JSON text frames; docs/conector.md):
//   server → tablet  {t: "ver", id, pagina, zona} | {t: "escribir", id, entrega}
//   tablet → server  {id, texto, png?, cuaderno?} answered | {id, error} refused |
//                    {id, texto, espera: true} a delivery for a notebook not open: kept queued
//   A page's answer names its notebook (`cuaderno`, the notebook's id); the next delivery
//   carries it (`entrega.notebook`), so marks never land in another notebook.
//   "ping" → "pong", every minute from the tablet, to keep the connection alive.

import { DurableObject } from "cloudflare:workers";
import { handle } from "./mcp.js";
import { Vinculo, bearer } from "./vinculo.js";

const WAIT = 8000; // ms for the tablet to answer; Claude never waits longer

export class Mesa extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.pending = new Map();
    this.vinculo = new Vinculo(ctx.storage);
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair("ping", "pong"));
  }

  async fetch(request) {
    const path = new URL(request.url).pathname;
    if (path === "/mcp") {
      this.origin = new URL(request.url).origin;
      const { status, json } = await handle(await request.text(), this);
      return json === undefined ? new Response(null, { status }) : Response.json(json, { status });
    }
    if (path === "/tableta") return this.connect(request);
    if (path === "/vincular") return this.link(request);
    return new Response("No existe", { status: 404 });
  }

  // --- the tablet ---

  async connect(request) {
    if (request.headers.get("upgrade")?.toLowerCase() !== "websocket") return new Response("Solo WebSocket", { status: 426 });
    if (!(await this.vinculo.valid(bearer(request)))) return new Response("Tablet no vinculada", { status: 401 });
    for (const old of this.ctx.getWebSockets()) old.close(4000, "Otra conexión");
    const [client, server] = Object.values(new WebSocketPair());
    this.ctx.acceptWebSocket(server);
    // What Claude left while the tablet was away; the tablet confirms each and ignores repeats.
    for (const [key, delivery] of await this.ctx.storage.list({ prefix: "cola:" })) {
      server.send(JSON.stringify({ t: "escribir", id: key.slice(5), entrega: delivery }));
    }
    return new Response(null, { status: 101, webSocket: client });
  }

  async link(request) {
    if (request.method !== "POST") return new Response(null, { status: 405 });
    let code;
    try {
      code = (await request.json()).codigo;
    } catch {
      return new Response("JSON inválido", { status: 400 });
    }
    const token = await this.vinculo.redeem(code);
    if (!token) return Response.json({ error: "Código incorrecto o vencido: pedile a Claude uno nuevo." }, { status: 403 });
    for (const old of this.ctx.getWebSockets()) old.close(4001, "Vinculada de nuevo");
    return Response.json({ token });
  }

  async webSocketMessage(ws, data) {
    if (typeof data !== "string") return;
    let m;
    try {
      m = JSON.parse(data);
    } catch {
      return;
    }
    if (typeof m?.id !== "string") return;
    if (!m.espera) await this.ctx.storage.delete("cola:" + m.id);
    if (typeof m.cuaderno === "string") await this.ctx.storage.put("cuaderno", m.cuaderno);
    const waiting = this.pending.get(m.id);
    if (waiting) {
      this.pending.delete(m.id);
      waiting(m.error ? { error: String(m.error) } : { texto: m.texto, png: m.png });
    }
  }

  async webSocketClose(ws, code) {
    try { ws.close(code, "Cerrada"); } catch {}
  }

  // --- what mcp.js asks of the tablet ---

  ask(message, id = crypto.randomUUID()) {
    const socket = this.ctx.getWebSockets()[0];
    if (!socket) return Promise.resolve({ offline: true });
    return new Promise((resolve) => {
      const timer = setTimeout(() => {
        this.pending.delete(id);
        resolve({ late: true });
      }, WAIT);
      this.pending.set(id, (answer) => {
        clearTimeout(timer);
        resolve(answer);
      });
      try {
        socket.send(JSON.stringify({ ...message, id }));
      } catch {
        clearTimeout(timer);
        this.pending.delete(id);
        resolve({ offline: true });
      }
    });
  }

  async deliver(delivery) {
    const notebook = await this.ctx.storage.get("cuaderno");
    if (notebook) delivery.notebook = notebook;
    await this.ctx.storage.put("cola:" + delivery.id, delivery);
    return this.ask({ t: "escribir", entrega: delivery }, delivery.id);
  }

  async pairingCode() {
    const code = await this.vinculo.code();
    return { code, link: `${this.origin}/vincular/${code}` };
  }
}
