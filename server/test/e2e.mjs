// End to end against the real runtime (`wrangler dev`, workerd on this machine), with a stand-in
// tablet: linking, a page asked and answered, a delivery queued while the tablet is away and
// handed over when it comes back, the keep-alive ping, and the timings. `npm run e2e`.
import { spawn } from "node:child_process";
import { writeFileSync, rmSync } from "node:fs";
import assert from "node:assert/strict";

const PORT = 8787 + Math.floor(Math.random() * 500);
const BASE = `http://127.0.0.1:${PORT}`;
const KEY = "clave-de-prueba-" + Math.random().toString(36).slice(2);

writeFileSync(".dev.vars", `CONECTOR_KEY=${KEY}\n`);
rmSync(".wrangler/state", { recursive: true, force: true });
const dev = spawn("npx", ["wrangler", "dev", "--port", String(PORT), "--ip", "127.0.0.1"], { stdio: ["ignore", "pipe", "pipe"], detached: true });
let log = "";
dev.stdout.on("data", (d) => (log += d));
dev.stderr.on("data", (d) => (log += d));

const step = (s) => process.env.DEBUG && console.log("·", s);
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
let n = 0;
async function mcp(method, params, key = KEY) {
  const r = await fetch(`${BASE}/mcp`, {
    method: "POST",
    headers: { authorization: `Bearer ${key}`, "content-type": "application/json", accept: "application/json, text/event-stream" },
    body: JSON.stringify({ jsonrpc: "2.0", id: ++n, method, params }),
  });
  return { status: r.status, json: r.status === 200 ? await r.json() : null };
}
const tool = async (name, args = {}) => (await mcp("tools/call", { name, arguments: args })).json.result;

/** A stand-in tablet: answers "ver" with a caption and a tiny picture, confirms deliveries. */
function tabletSocket(token, got = []) {
  return new Promise((resolve, reject) => {
    const ws = new WebSocket(`ws://127.0.0.1:${PORT}/tableta`, { headers: { authorization: `Bearer ${token}` } });
    ws.onopen = () => resolve(ws);
    ws.onerror = () => reject(new Error("socket refused"));
    ws.onmessage = (e) => {
      if (e.data === "pong") return got.push("pong");
      const m = JSON.parse(e.data);
      got.push(m);
      if (m.t === "ver") ws.send(JSON.stringify({ id: m.id, texto: `Circuitos · Teoría · pág. ${m.pagina ?? 4} · ${m.zona}`, png: "iVBORw0KGgo=", cuaderno: "nb-circuitos" }));
      if (m.t === "escribir" && m.entrega.notebook === "nb-otro") ws.send(JSON.stringify({ id: m.id, texto: "Ese cuaderno no está abierto", espera: true }));
      else if (m.t === "escribir") ws.send(JSON.stringify({ id: m.id, texto: `Marcado en la pág. ${m.entrega.page}` }));
    };
  });
}

try {
  for (let i = 0; ; i++) {
    try { if ((await fetch(BASE + "/", { signal: AbortSignal.timeout(1000) })).ok) break; } catch (e) { step("waiting " + (e.cause?.code ?? e.name)); }
    if (i > 120) throw new Error("wrangler dev did not start:\n" + log);
    await sleep(500);
  }

  step("started");
  assert.equal((await mcp("tools/list", {}, "otra")).status, 401, "a wrong key is refused");
  for (const headers of [{ "x-api-key": KEY }, { authorization: KEY }]) {
    const r = await fetch(`${BASE}/mcp`, { method: "POST", headers, body: JSON.stringify({ jsonrpc: "2.0", id: 0, method: "ping" }) });
    assert.equal(r.status, 200, "the key in another header claude.ai may choose");
  }
  assert.equal((await fetch(`${BASE}/mcp`, { method: "POST", body: "{}" })).status, 401, "no key, no entry");
  assert.equal((await mcp("initialize", { protocolVersion: "2025-06-18" })).json.result.serverInfo.name, "cuaderno");

  step("initialized");
  let r = await tool("ver_pagina");
  assert.equal(r.isError, true);
  assert.match(r.content[0].text, /no está conectada/);

  // Away: Claude writes, it waits in the queue.
  r = await tool("escribir", { pagina: 7, marcas: [{ kind: "check", x: 420, y: 355 }] });
  assert.match(r.content[0].text, /cola/);

  step("queued");
  // Linking: a wrong code, then the right one, which works once.
  const linkText = (await tool("vincular_tablet")).content[0].text;
  const page = linkText.match(/https?:\/\/\S+\/vincular\/(\d{6})/);
  assert.ok(page, linkText);
  const code = page[1];
  const html = await (await fetch(page[0])).text();
  assert.match(html, new RegExp(`intent://vincular\\?servidor=${encodeURIComponent(BASE).replace(/[.]/g, "\\.")}&codigo=${code}`), "the page hands server and code to the app");
  const link = (c) => fetch(`${BASE}/vincular`, { method: "POST", body: JSON.stringify({ codigo: c }) });
  assert.equal((await link(code === "000000" ? "000001" : "000000")).status, 403);
  const token = (await (await link(code)).json()).token;
  assert.ok(token, "opening the page did not spend the code");
  assert.equal((await link(code)).status, 403, "a code works once");
  await assert.rejects(tabletSocket("no-es-el-token-de-la-tablet"), "an unknown tablet is refused");

  step("linked");
  // Back: the queued delivery arrives on connecting, and is confirmed.
  const got = [];
  const ws = await tabletSocket(token, got);
  await sleep(300);
  assert.equal(got[0]?.t, "escribir", "the queued delivery came on connecting");
  assert.equal(got[0].entrega.page, 7);

  step("connected");
  // Live: a page, timed.
  let t0 = performance.now();
  r = await tool("ver_pagina", { zona: "ultimo" });
  const pageMs = performance.now() - t0;
  assert.deepEqual(r.content.map((c) => c.type), ["text", "image"]);
  assert.match(r.content[0].text, /pág\. 4 · ultimo/);
  r = await tool("ver_pagina", { pagina: 3 });
  assert.match(r.content[0].text, /pág\. 3/);

  t0 = performance.now();
  r = await tool("escribir", { pagina: 5, marcas: [{ kind: "ring", x: 1, y: 2, width: 30, height: 10 }] });
  const writeMs = performance.now() - t0;
  assert.equal(r.content[0].text, "Marcado en la pág. 5");
  assert.equal(got.at(-1).entrega.notebook, "nb-circuitos", "a delivery names the notebook last seen");

  step("live calls");
  // The keep-alive.
  ws.send("ping");
  await sleep(200);
  assert.ok(got.includes("pong"));

  step("ping");
  // Confirmed deliveries are not handed over again.
  ws.close();
  await sleep(300);
  const again = [];
  const ws2 = await tabletSocket(token, again);
  await sleep(300);
  assert.equal(again.filter((m) => m.t === "escribir").length, 0, "nothing left in the queue");
  ws2.close();

  console.log(`e2e ok · ver_pagina ${pageMs.toFixed(0)} ms · escribir ${writeMs.toFixed(0)} ms (this machine, no network)`);
} catch (e) {
  console.error(e);
  console.error(log.slice(-3000));
  process.exitCode = 1;
} finally {
  try { process.kill(-dev.pid, "SIGTERM"); } catch {}
  rmSync(".dev.vars", { force: true });
  process.exit();
}
