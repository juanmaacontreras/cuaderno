# The connector: Claude and the tablet, live

Decisions 2026-12-04. Claude sees the page as it is the moment he asks, and what Claude marks
reaches the tablet at once, with no button and no Drive in between. The Drive stays as the
notebooks' backup.

```
claude.ai / Claude app / Claude Code ──MCP──▶ Worker ──WebSocket──▶ tablet (Cuaderno open)
                                    (Cloudflare, free)
```

## Parts

- **`server/`**, a Cloudflare Worker with one Durable Object (`Mesa`). It only relays: what a
  page looks like and what a mark means is the tablet's (`core`), so the server knows the
  tools' names and shapes and nothing about notebooks.
  - `POST /mcp`: Claude, MCP over Streamable HTTP, stateless, plain JSON answers. The key
    (`CONECTOR_KEY`, a Worker secret) is entered once in claude.ai's "Add custom connector"
    dialog; accepted as `Authorization: Bearer …`, bare `Authorization` or `X-Api-Key`.
  - `GET /tableta`: the tablet's WebSocket, with its token as `Authorization: Bearer …`.
  - `POST /vincular`: `{"codigo": "123456"}` → `{"token": "…"}`.
  - `GET /vincular/<code>`: the page Claude's link opens on the tablet, a button into the app
    (`cuaderno://vincular?servidor=…&codigo=…`). Opening it spends nothing: the app trades the code.
- **The app**: `cloud/ClaudeLive.kt` (OkHttp's WebSocket: open while a notebook is in front,
  closed on pause, a "ping" a minute, reconnecting after 2, 5, 15, 30, then 60 s;
  `Live.retryAfter`), `LinkActivity` (the link), `WriteActivity.answerClaude`: `ver` drawn
  behind the pen (`NowImage.shot`, the same picture as `ahora.png`; `zona: ultimo` from
  `Reading.recent`), `escribir` through `Document.receive`, only into the notebook it names.
  The messages are `core`'s `Live`. While linked, `ahora.png` is not uploaded (`CloudNow.paused`)
  and the card leaves out its section: Claude asks the tablet, or is told it is away; unlinking
  brings it back. Screens: `docs/design/conector-real-*.png`
  (`LiveScreenTest`); the mock-ups before them, `conector-{mirando,tarjeta,vincular}.png`.

## Tools (what Claude sees)

Few and short: their descriptions go with every turn while the connector is on (~580 tokens
for all three; `mcp.test.js` fails if the list grows past 3,200 characters).

| Tool | Does | Answer |
|---|---|---|
| `ver_pagina` | `pagina` (another of the open notebook; default the open one), `zona` (`pagina` or `ultimo`: only what was written last) | the caption and the PNG, one call |
| `escribir` | `pagina`, `marcas` (the marks of a delivery, `docs/format.md`), `imagen` (`{width, top}` when `ver_pagina` gave one) | the tablet's words ("Marcado en la pág. 7") |
| `vincular_tablet` | a link for the tablet (a 6-digit code inside) | the link |

**Changing a tool's name or parameters** changes what his other Claudes were told: in the same
change, the `mirar-nota` skill (his dotfiles), the study repo's `/clase` and
`docs/claude-escribe.md` (with its Drive copy, `Cuaderno/LEEME-claude.md`). All three point at
the connector first since 2026-12-04.

Statements (a new page with a picture) still go through the Drive (`docs/claude-escribe.md`):
sending a picture through a tool call would make Claude write it out in base64, which costs
more than the Drive's upload.

## Tablet protocol

JSON text frames.

- server → tablet: `{"t": "ver", "id", "pagina": n|null, "zona": "pagina"|"ultimo"}`,
  `{"t": "escribir", "id", "entrega": {…a delivery, format.md…}}`.
- tablet → server: `{"id", "texto", "png"?, "cuaderno"?}` (base64 PNG; the notebook's id) or
  `{"id", "error"}`. Every message with an id also confirms a delivery with that id, except
  `{"id", "texto", "espera": true}`: a delivery for a notebook that is not open, kept queued.
- A page's answer names its notebook; the next delivery carries it (`entrega.notebook`), so
  marks never land in another notebook.
- `"ping"` → `"pong"`, every 60 s from the tablet while open, answered by Cloudflare without
  waking the object (`setWebSocketAutoResponse`).
- The tablet answers within 8 s or Claude is told "no contestó"; with no socket Claude is told
  at once. A delivery is kept until the tablet confirms it and is handed over again on the next
  connection; the app ignores ids it already took in (`delivered`).
- A new connection closes the one before; a new link closes and replaces the old tablet.

## Linking and keys

- `CONECTOR_KEY`: a long random key (`openssl rand`, made on the PC without showing it), kept as a
  repository secret (the workflow puts it in the Worker) and in claude.ai. Never in git or Drive. GitHub cannot show a secret again: a lost key is replaced by a new one and
  a new run of "Connector".
- The tablet never sees that key. Claude's `vincular_tablet` gives a link with a 6-digit code
  (10 min, 5 wrong tries kill it); tapped on the tablet, the app trades it once for a 256-bit
  token it keeps; the server keeps only its SHA-256. A 401 on connecting forgets the token.

## Cost, measured

- **Server:** free plan (100,000 requests a day; a page asked is two or three). The idle socket
  costs nothing: the object hibernates and pings are answered without waking it.
- **Tokens:** a page costs what the picture costs, the same as `ahora.png` or a pasted
  screenshot (1000 px wide, cut below the ink: ~1,900 for a full A4, less for half);
  `zona: ultimo` costs a fraction. One tool call instead of the Drive's search and download.
  The tools' descriptions, ~580 tokens a turn in claude.ai; in Claude Code they load on use.
- **Time:** relay on this machine (`npm run e2e`, `wrangler dev`): ~10 ms per call. The app
  against that server (`tools/live-check.sh`, Robolectric drawing included): ~180 ms for a page,
  a 25 KB picture. Real: plus the network both ways; to measure in the first real test.
- **Battery:** one open socket and a ping a minute while a notebook is open, instead of today's
  look at the Drive every 30 s and an upload after every pause. To measure after a class.

## Checks

```bash
cd server && npm ci && npm test      # tools, deliveries, linking (node:test)
npm run e2e                          # the real runtime (workerd) with a stand-in tablet
gradle test                          # LiveTest (core), ClaudeLiveTest (the screen, a stand-in server)
tools/live-check.sh                  # the real app against the real server, here
```

Both run in "Check" on every push; "Connector" publishes `server/` from main once the
Cloudflare secrets exist.

## Putting it in place (Juanma, once)

1. **Cloudflare** (free): sign up at dash.cloudflare.com; Workers & Pages → choose the
   `workers.dev` subdomain. Copy the **Account ID** (right column of Workers & Pages). My
   Profile → API Tokens → Create Token → template "Edit Cloudflare Workers" → copy the token.
2. **The key:** a long random password from a password manager (Google's, Samsung Pass).
3. **GitHub** → the repo → Settings → Secrets and variables → Actions → New repository
   secret, three times: `CLOUDFLARE_API_TOKEN`, `CLOUDFLARE_ACCOUNT_ID`, `CONECTOR_KEY`.
   Then Actions → Connector → Run workflow. The address is
   `https://cuaderno-conector.<subdomain>.workers.dev/mcp`.
4. **claude.ai** → Settings → Connectors → Add custom connector: name `Cuaderno`, that
   address, sign-in **API key** with the key from step 2 (or Request headers →
   `authorization` → the key).
5. **Tablet:** in a chat with Claude on the tablet, «vinculá mi tablet» → tap the link →
   "Abrir en Cuaderno". The cloud turns green.
6. **His claude.ai preferences:** the Cuaderno lines become one: «mirá mi nota» = `ver_pagina`
   of the Cuaderno connector (zona «ultimo» for a step); with no tablet connected, the Drive's
   `Cuaderno/ahora.png`.
