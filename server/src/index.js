// Cuaderno's connector (docs/conector.md). Routes:
//   POST /mcp       Claude, with the key set in claude.ai once (CONECTOR_KEY), in whichever
//                   header the dialog sends it: `Authorization: Bearer …`, bare, or `X-Api-Key`
//   GET  /tableta   the tablet's WebSocket, with its own token from linking
//   POST /vincular  the tablet trades a 6-digit code for that token
//   GET  /vincular/<code>  the page Claude's link opens on the tablet: a button into the app
//                   (cuaderno://vincular), which then does the POST; opening it uses nothing up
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
    const link = /^\/vincular\/(\d{6})$/.exec(path);
    if (link && request.method === "GET") return linkPage(new URL(request.url).origin, link[1]);
    if (path === "/") return new Response("Cuaderno · conector\n");
    return new Response("No existe", { status: 404 });
  },
};

/**
 * Opened on the tablet from Claude's message. Only a button: a link preview or a browser that
 * loads pages ahead must not spend the code, so the app trades it, not this page.
 */
function linkPage(origin, code) {
  const query = `servidor=${encodeURIComponent(origin)}&codigo=${code}`;
  const intent = `intent://vincular?${query}#Intent;scheme=cuaderno;package=com.cuaderno.app;end`;
  const html = `<!doctype html><html lang="es"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Vincular Cuaderno</title><style>
body{margin:0;min-height:100vh;display:grid;place-items:center;background:#2E3440;color:#D8DEE9;font:16px/1.5 system-ui,sans-serif}
main{max-width:420px;padding:32px;text-align:center}h1{color:#ECEFF4;font-size:22px;margin:0 0 8px}
a.go{display:inline-block;margin:24px 0 12px;padding:14px 28px;border-radius:24px;background:#88C0D0;color:#2E3440;font-weight:700;text-decoration:none}
p.small{color:#8792A8;font-size:14px}a{color:#88C0D0}</style></head><body><main>
<h1>Conectar Cuaderno con Claude</h1><p>Desde la tablet, tocá el botón: Cuaderno se vincula solo.</p>
<a class="go" href="${intent}">Abrir en Cuaderno</a>
<p class="small">¿No abre? <a href="cuaderno://vincular?${query}">Probá este enlace</a>. El código vale 10 minutos.</p>
</main></body></html>`;
  return new Response(html, { headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store", "x-robots-tag": "noindex" } });
}
