import { test } from "node:test";
import assert from "node:assert/strict";
import { handle, TOOLS } from "../src/mcp.js";
import { Vinculo, CODE_LIFE, TRIES } from "../src/vinculo.js";

const rpc = (method, params, id = 1) => JSON.stringify({ jsonrpc: "2.0", id, method, params });

function tablet(answer = { texto: "Circuitos · Teoría · pág. 4 de 6 · 10:31", png: "iVBOR" }) {
  const sent = [];
  return {
    sent,
    ask: async (m) => (sent.push(m), answer),
    deliver: async (d) => (sent.push(d), answer),
    pairingCode: async () => ({ code: "123456", link: "https://x.workers.dev/vincular/123456" }),
  };
}

test("initialize keeps a protocol it knows, and offers only tools", async () => {
  const { json } = await handle(rpc("initialize", { protocolVersion: "2025-06-18", capabilities: {} }), tablet());
  assert.equal(json.result.protocolVersion, "2025-06-18");
  assert.deepEqual(json.result.capabilities, { tools: {} });
  const newer = await handle(rpc("initialize", { protocolVersion: "2099-01-01" }), tablet());
  assert.equal(newer.json.result.protocolVersion, "2025-11-25");
});

test("a notification gets 202 and no body", async () => {
  const r = await handle(JSON.stringify({ jsonrpc: "2.0", method: "notifications/initialized" }), tablet());
  assert.equal(r.status, 202);
  assert.equal(r.json, undefined);
});

test("the tools stay few and short: they cost tokens on every turn", async () => {
  const { json } = await handle(rpc("tools/list"), tablet());
  assert.deepEqual(json.result.tools.map((t) => t.name), ["ver_pagina", "escribir", "vincular_tablet"]);
  // The whole list, as Claude receives it. Raise only with a reason in docs/decisions.md.
  assert.ok(JSON.stringify(TOOLS).length < 3200, `tools are ${JSON.stringify(TOOLS).length} characters`);
});

test("ver_pagina answers the tablet's caption and picture in one call", async () => {
  const t = tablet();
  const { json } = await handle(rpc("tools/call", { name: "ver_pagina", arguments: { zona: "ultimo" } }), t);
  assert.deepEqual(t.sent, [{ t: "ver", pagina: null, zona: "ultimo" }]);
  assert.deepEqual(json.result.content, [
    { type: "text", text: "Circuitos · Teoría · pág. 4 de 6 · 10:31" },
    { type: "image", data: "iVBOR", mimeType: "image/png" },
  ]);
  assert.equal(json.result.isError, undefined);
});

test("ver_pagina with no tablet says so at once", async () => {
  const { json } = await handle(rpc("tools/call", { name: "ver_pagina", arguments: {} }), tablet({ offline: true }));
  assert.equal(json.result.isError, true);
  assert.match(json.result.content[0].text, /no está conectada/);
  const late = await handle(rpc("tools/call", { name: "ver_pagina", arguments: {} }), tablet({ late: true }));
  assert.match(late.json.result.content[0].text, /no contestó/);
});

test("ver_pagina refuses a bad page before asking the tablet", async () => {
  const t = tablet();
  const { json } = await handle(rpc("tools/call", { name: "ver_pagina", arguments: { pagina: 0 } }), t);
  assert.equal(json.result.isError, true);
  assert.equal(t.sent.length, 0);
});

test("escribir sends a delivery in the format the app already reads", async () => {
  const t = tablet({ texto: "Marcado en la pág. 7" });
  const marks = [{ kind: "ring", x: 380, y: 480, width: 108, height: 38 }, { kind: "note", x: 660, y: 470, text: "revisá", toX: 490, toY: 495 }];
  const { json } = await handle(rpc("tools/call", { name: "escribir", arguments: { pagina: 7, marcas: marks, imagen: { width: 1000, top: -400 } } }), t);
  const d = t.sent[0];
  assert.equal(d.cuaderno, 1);
  assert.equal(d.page, 7);
  assert.deepEqual(d.marks, marks);
  assert.deepEqual(d.image, { width: 1000, top: -400 });
  assert.match(d.id, /^conector-\d{8}-\d{6}-[a-z0-9]+$/);
  assert.equal(json.result.content[0].text, "Marcado en la pág. 7");
});

test("escribir with the tablet away queues, and says so", async () => {
  const { json } = await handle(rpc("tools/call", { name: "escribir", arguments: { pagina: 1, marcas: [{ kind: "check", x: 1, y: 2 }] } }), tablet({ offline: true }));
  assert.match(json.result.content[0].text, /cola/);
  assert.equal(json.result.isError, undefined);
});

test("escribir refuses marks the app could not draw", async () => {
  for (const marcas of [[], [{ kind: "star", x: 1, y: 1 }], [{ kind: "box", x: 1, y: 1 }], [{ kind: "note", x: 1, y: 1 }]]) {
    const t = tablet();
    const { json } = await handle(rpc("tools/call", { name: "escribir", arguments: { pagina: 1, marcas } }), t);
    assert.equal(json.result.isError, true, JSON.stringify(marcas));
    assert.equal(t.sent.length, 0);
  }
});

test("vincular_tablet gives the link", async () => {
  const { json } = await handle(rpc("tools/call", { name: "vincular_tablet", arguments: {} }), tablet());
  assert.match(json.result.content[0].text, /https:\/\/x\.workers\.dev\/vincular\/123456/);
});

test("garbage, unknown methods and batches", async () => {
  assert.equal((await handle("{", tablet())).json.error.code, -32700);
  assert.equal((await handle(rpc("resources/list"), tablet())).json.error.code, -32601);
  const both = await handle(`[${rpc("ping", {}, 1)},${rpc("ping", {}, 2)}]`, tablet());
  assert.deepEqual(both.json.map((a) => a.id), [1, 2]);
});

// --- linking ---

function store() {
  const m = new Map();
  return { m, get: async (k) => m.get(k), put: async (k, v) => void m.set(k, v), delete: async (k) => void m.delete(k) };
}

test("a code is traded once for a token that then opens the socket", async () => {
  const v = new Vinculo(store());
  const code = await v.code();
  assert.match(code, /^\d{6}$/);
  const token = await v.redeem(code);
  assert.ok(token.length >= 40);
  assert.equal(await v.valid(token), true);
  assert.equal(await v.valid(token.slice(0, -1) + (token.endsWith("A") ? "B" : "A")), false);
  assert.equal(await v.redeem(code), null, "used once");
});

test("only the token's hash is kept", async () => {
  const s = store();
  const v = new Vinculo(s);
  const token = await v.redeem(await v.code());
  assert.ok(![...s.m.values()].some((x) => JSON.stringify(x).includes(token)));
});

test("a code dies after its time and after five wrong tries", async () => {
  let now = 0;
  const v = new Vinculo(store(), () => now);
  const code = await v.code();
  now = CODE_LIFE + 1;
  assert.equal(await v.redeem(code), null);

  now = 0;
  const other = await v.code();
  const wrong = other === "000000" ? "000001" : "000000";
  for (let i = 0; i < TRIES; i++) assert.equal(await v.redeem(wrong), null);
  assert.equal(await v.redeem(other), null, "dead after five wrong tries");
});

test("a new link replaces the tablet before it", async () => {
  const v = new Vinculo(store());
  const first = await v.redeem(await v.code());
  const second = await v.redeem(await v.code());
  assert.equal(await v.valid(first), false);
  assert.equal(await v.valid(second), true);
});
