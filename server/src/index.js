// Cuaderno's connector (docs/conector.md). Routes:
//   POST /mcp       Claude, with the key set in claude.ai once (CONECTOR_KEY), in whichever
//                   header the dialog sends it: `Authorization: Bearer …`, bare, or `X-Api-Key`
//   GET  /tableta   the tablet's WebSocket, with its own token from linking
//   POST /vincular  the tablet trades a 6-digit code for that token
// Everything goes to one Durable Object (one person, one tablet).

import { claudeKey, equal } from "./vinculo.js";

export { Mesa } from "./mesa.js";

export default {
  async fetch(request, env) {
    const path = new URL(request.url).pathname;
    const mesa = () => env.MESA.get(env.MESA.idFromName("mesa"));
    if (path === "/mcp") {
      const key = claudeKey(request);
      if (!env.CONECTOR_KEY || !key || !equal(key, env.CONECTOR_KEY)) {
        return new Response("Falta la clave del conector", { status: 401, headers: { "WWW-Authenticate": "Bearer" } });
      }
      if (request.method !== "POST") return new Response(null, { status: 405, headers: { Allow: "POST" } });
      return mesa().fetch(request);
    }
    if (path === "/tableta" || path === "/vincular") return mesa().fetch(request);
    if (path === "/") return new Response("Cuaderno · conector\n");
    return new Response("No existe", { status: 404 });
  },
};
