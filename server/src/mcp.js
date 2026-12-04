// Claude's side of the connector: MCP over Streamable HTTP, stateless, plain JSON answers.
// It only relays: what a page looks like and what a mark means is the tablet's (core), so this
// file knows the tools' names and shapes and nothing about notebooks. Every word here is read
// by Claude on every turn the connector is on: keep the descriptions short (docs/conector.md).

export const PROTOCOLS = ["2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05"];

const KINDS = ["check", "cross", "ring", "box", "note"];

export const TOOLS = [
  {
    name: "ver_pagina",
    description:
      "La página que Juanma tiene abierta en Cuaderno (su tablet), dibujada ahora. Arriba: materia · cuaderno · pág. · hora; " +
      "«abajo, en blanco»: la página termina ahí. Para «mirá mi nota» o lo que está escribiendo.",
    inputSchema: {
      type: "object",
      properties: {
        pagina: { type: "integer", minimum: 1, description: "Otra del mismo cuaderno (p. ej. la anterior, si el ejercicio empieza ahí). Sin esto: la abierta." },
        zona: { type: "string", enum: ["pagina", "ultimo"], description: "«ultimo»: solo lo último que escribió, más barato. Por defecto, la página." },
      },
      additionalProperties: false,
    },
    annotations: { readOnlyHint: true },
  },
  {
    name: "escribir",
    description:
      "Marca en violeta sobre la página, sin tocar su tinta; solo si él lo pide. x, y en píxeles de la imagen de ver_pagina. " +
      "check/cross: centrados en x, y. ring/box: caja x, y, width, height. note: text corto (<40) en un blanco, flecha opcional a toX, toY. " +
      "Estudiando: marcar dónde mirar, nunca la respuesta.",
    inputSchema: {
      type: "object",
      properties: {
        pagina: { type: "integer", minimum: 1 },
        marcas: {
          type: "array",
          minItems: 1,
          maxItems: 50,
          items: {
            type: "object",
            properties: {
              kind: { type: "string", enum: KINDS },
              x: { type: "number" }, y: { type: "number" },
              width: { type: "number" }, height: { type: "number" },
              text: { type: "string", maxLength: 140 },
              toX: { type: "number" }, toY: { type: "number" },
            },
            required: ["kind", "x", "y"],
          },
        },
        imagen: {
          type: "object",
          description: "Solo si ver_pagina dio una («imagen: …»): copiala.",
          properties: { width: { type: "number" }, top: { type: "number" } },
        },
      },
      required: ["pagina", "marcas"],
      additionalProperties: false,
    },
  },
  {
    name: "vincular_tablet",
    description: "Un enlace para vincular la tablet con Cuaderno, que él toca desde la tablet. Solo si él lo pide.",
    inputSchema: { type: "object", properties: {}, additionalProperties: false },
  },
];

/**
 * The tablet as this file sees it (the Durable Object, or a stand-in in the tests):
 * - `ask(message)` → `{texto, png?}` answered, `{error}` refused, `{offline: true}` no tablet,
 *   `{late: true}` no answer in time.
 * - `deliver(delivery)` → like ask, but a delivery that does not get through stays queued.
 * - `pairingCode()` → `{code, link}`: a fresh 6-digit code and the page that hands it to the app.
 */
export async function handle(body, tablet) {
  let parsed;
  try {
    parsed = JSON.parse(body);
  } catch {
    return { status: 400, json: rpcError(null, -32700, "JSON inválido") };
  }
  if (Array.isArray(parsed)) {
    const answers = (await Promise.all(parsed.map((m) => one(m, tablet)))).filter(Boolean);
    return answers.length ? { status: 200, json: answers } : { status: 202 };
  }
  const answer = await one(parsed, tablet);
  return answer ? { status: 200, json: answer } : { status: 202 };
}

async function one(message, tablet) {
  if (!message || message.jsonrpc !== "2.0" || typeof message.method !== "string") {
    // A response or garbage: nothing to answer unless it carries an id.
    return message && message.id !== undefined && message.method === undefined ? null : rpcError(message?.id ?? null, -32600, "Pedido inválido");
  }
  const { id, method, params } = message;
  if (id === undefined) return null; // a notification
  switch (method) {
    case "initialize": {
      const asked = params?.protocolVersion;
      return ok(id, {
        protocolVersion: PROTOCOLS.includes(asked) ? asked : PROTOCOLS[0],
        capabilities: { tools: {} },
        serverInfo: { name: "cuaderno", version: "1" },
      });
    }
    case "ping":
      return ok(id, {});
    case "tools/list":
      return ok(id, { tools: TOOLS });
    case "tools/call":
      return call(id, params ?? {}, tablet);
    default:
      return rpcError(id, -32601, `No existe: ${method}`);
  }
}

async function call(id, params, tablet) {
  const args = params.arguments ?? {};
  switch (params.name) {
    case "ver_pagina": {
      if (args.pagina !== undefined && !(Number.isInteger(args.pagina) && args.pagina >= 1)) return bad(id, "pagina: un entero desde 1");
      if (args.zona !== undefined && !["pagina", "ultimo"].includes(args.zona)) return bad(id, "zona: «pagina» o «ultimo»");
      const answer = await tablet.ask({ t: "ver", pagina: args.pagina ?? null, zona: args.zona ?? "pagina" });
      return ok(id, page(answer));
    }
    case "escribir": {
      const problem = checkMarks(args);
      if (problem) return bad(id, problem);
      const delivery = { cuaderno: 1, id: deliveryId(), page: args.pagina, marks: args.marcas };
      if (args.imagen) delivery.image = args.imagen;
      const answer = await tablet.deliver(delivery);
      return ok(id, written(answer));
    }
    case "vincular_tablet": {
      const { link } = await tablet.pairingCode();
      return ok(id, text(`Que lo toque desde la tablet: ${link} (vale 10 minutos, una vez). Si chatea desde otro aparato, que lo abra en el navegador de la tablet.`));
    }
    default:
      return rpcError(id, -32602, `No existe la herramienta: ${params.name}`);
  }
}

const OFFLINE = "La tablet no está conectada (Cuaderno cerrado o sin internet). Pedile que abra el cuaderno.";

function page(answer) {
  if (answer.offline) return text(OFFLINE, true);
  if (answer.late) return text("La tablet no contestó a tiempo. Probá de nuevo en un momento.", true);
  if (answer.error) return text(answer.error, true);
  const content = [{ type: "text", text: answer.texto ?? "" }];
  if (answer.png) content.push({ type: "image", data: answer.png, mimeType: "image/png" });
  return { content };
}

function written(answer) {
  if (answer.offline) return text("Quedó en cola: aparece en la tablet cuando abra Cuaderno.");
  if (answer.late) return text("Enviado; la tablet no confirmó todavía. Si no aparece ahora, aparece cuando abra Cuaderno.");
  if (answer.error) return text(answer.error, true);
  return text(answer.texto ?? "Listo.");
}

function checkMarks(args) {
  if (!(Number.isInteger(args.pagina) && args.pagina >= 1)) return "pagina: un entero desde 1";
  if (!Array.isArray(args.marcas) || args.marcas.length < 1 || args.marcas.length > 50) return "marcas: de 1 a 50";
  for (const m of args.marcas) {
    if (!m || !KINDS.includes(m.kind)) return `kind: uno de ${KINDS.join(", ")}`;
    if (typeof m.x !== "number" || typeof m.y !== "number") return "x, y: números";
    if ((m.kind === "ring" || m.kind === "box") && !(m.width > 0 && m.height > 0)) return `${m.kind}: width y height`;
    if (m.kind === "note" && !(typeof m.text === "string" && m.text.length > 0 && m.text.length <= 140)) return "note: text de 1 a 140";
  }
  return null;
}

function deliveryId() {
  const t = new Date().toISOString().replace(/[-:]/g, "").replace("T", "-").slice(0, 15);
  return `conector-${t}-${Math.random().toString(36).slice(2, 6)}`;
}

const text = (t, isError = false) => (isError ? { content: [{ type: "text", text: t }], isError: true } : { content: [{ type: "text", text: t }] });
const ok = (id, result) => ({ jsonrpc: "2.0", id, result });
const bad = (id, why) => ok(id, text(why, true));
const rpcError = (id, code, message) => ({ jsonrpc: "2.0", id, error: { code, message } });
