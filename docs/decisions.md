# Decisions

Newest first. "origen" says who decided: Juanma, or Claude (a suggestion until he confirms).
The plan (`plan.md`) is corrected here when reality contradicts it.

## 2026-12-27

- **The update notice is the one of all his apps** (origen: Juanma, "que siempre la forma de que aparezca el cartel y de
  actualizar sea la misma"). `UpdateCard`, written by `estilo sync`, replaces the kit's `Updater` and the button among the
  actions: a card at the bottom, closed with its cross for 12 hours. "Versión N · buscar actualización" stays in the menu.
- **The design captures in the old colours are gone** (origen: Juanma asked for the old images to be found). They stay in
  the git history; `tools/screens.sh` draws the screens as they are.
- **Carbón, greys, instead of Nord's blue** (origen: Juanma, "armemos carbón", for every app and the desktop, and with a
  way back: "que no sea un quilombo"). `estilo` repaints `Ui.kt` and the rest, either way.
- **What is saved in a note is no longer tied to the look** (origen: Claude). The inks and highlighters keep their values
  and say `estilo:keep`: `Render.INK_ON_LIGHT` and `INK_ON_DARK`, `Ui.ACCENT`, `ACCENT_DEEP`, `GREEN_DEEP`, `ORANGE`. The
  interface over light paper has its own accent, `Ui.ACTION_DEEP`, and `Ui.DIM` is gone. Paper and rules do follow the
  look: a file only says light or dark. The picture Claude reads (`NowImage`) keeps its caption's ink.

## 2026-12-24

- **The look of all his apps, here too** (origen: Juanma, "quiero todas las apps con nord bonito y todo" and,
  of eleven Nord tones, "el 7 me gusta, quiero todo así, apps e iconos"). It lives in `~/projects/estilo`.
  What changes here: the interface's accent is Nord's light blue #81A1C1 (`Ui.ACTION`), no longer celeste;
  quiet text is #9AA4B6 (`Ui.QUIET`), easier to read; Lucide's line icons instead of Material Symbols
  Rounded (`Glyphs.kt`, written by `estilo sync`); buttons are full pills; the app icon is the graphite
  tile with the line drawing in light blue. The design stays the floating one of 2026-12-03.
- **Saved ink does not move** (origen: Claude): `ACCENT` and `DIM` keep their old values because pens, paper and
  the subjects' colours are stored with them (`NordTest`); only the interface moved to the two new names.

## 2026-12-05

- **The selection's actions (Copiar, Cortar, Borrar) show only when held** (origen: Juanma,
  "tiene que aparecer nada más si yo, una vez seleccionado, lo mantengo"). Taking something
  shows its box and nothing else; the pen or a finger held still on it for 0.5 s (the same time
  as "Pegar") shows the actions, and the selection does not move. Moving it puts them away until
  the next hold. Pasted and inserted pictures follow the same rule. Once one is tapped they go
  away (origen: Juanma): Copiar leaves the selection taken, Cortar and Borrar take it away.
- **A finger tap away from the selection lets go of it** (origen: Juanma), as the pen already
  did. The lasso stays in hand; if a finger's tap had taken a picture with the pen in hand, the
  pen comes back. A tap on another picture only lets go; a second tap takes it (origen: Claude).

## 2026-12-04

- **Real time with Claude through Cuaderno's own connector, not by polling the Drive** (origen:
  Juanma chose it, "me parece bien la B"; the design is Claude's, unbuilt). He wants the cloud
  button gone and both ways live. The Drive cannot tell the tablet that something changed without
  a server, so the options were: A, keep the Drive and poll faster (page up ~2 s after the pen
  lifts, a Drive changes check every 5-10 s: near real time, uploads nobody reads, polling with the
  pen still); B, a small server of ours (e.g. Cloudflare Workers, free) that keeps a connection
  with the tablet while a notebook is open and is also a custom connector (MCP) in claude.ai, with
  tools like `ver_pagina` (the tablet draws the page at that moment and answers in ~1 s: Claude
  always sees the latest) and `escribir` (reaches the tablet at once, in purple). B removes the
  button, `ahora.png` and the 20 s uploads, and spends less battery than today: the tablet sends
  only when Claude asks. The Drive stays as the notebooks' backup. Discarded: Firebase (Claude
  would still need the same server), Enlace (home network only). Limit, with any option: Claude
  acts when spoken to, it does not watch the tablet on its own.
  Before building: a first proof that a custom connector works in Claude Code cloud sessions and
  the Claude app, and that Claude sees an image a tool returns; if not, fall back to A. Needs a
  free Cloudflare account and a sign-in for the connector (they are his notes). Starts in plan
  mode with designs, like every phase.
- **B must cost no more than pasting a picture in the chat** (origen: Juanma, "quiero que gaste
  muy pocos tokens", no 5 minutes where 5 seconds would do). How (origen: Claude): one call
  answers "mirá mi nota" (the picture and its one-line header, ~1-2 s), instead of today's
  search, metadata and download through the Drive; few tools with short descriptions; writing
  carries its rules in the tool, not in a `LEEME-claude.md` read every time (~1,000 tokens);
  the picture stays at today's size or smaller (1000 px wide, cut below the ink, ~1,900 tokens
  for a full A4) and can be only the part written last; a tablet that does not answer in ~5 s
  fails at once ("la tablet no está conectada"), never a wait. No Claude watching on a loop.
  Measured in the first proof against the Drive way and a pasted screenshot.

- **The app part of the connector, built** (origen: Juanma, "te doy el ok de todo, tenés riendas
  libres"; the details are Claude's). Changes from the designs, found building it:
  - **Linking is a link, not six boxes:** typing a code would still leave the tablet without the
    server's address (his own `workers.dev` name, not something for the public repo or the APK).
    Claude's `vincular_tablet` gives a link; tapped on the tablet it opens a page with "Abrir en
    Cuaderno", and the app links by itself. Nothing to type. The page spends nothing: a link
    preview cannot use the code up.
  - **Marks never land in the wrong notebook:** the page's answer names its notebook; a later
    delivery carries it, and one for a notebook not open waits on the server until it opens.
  - **The Drive's `ahora.png` stays as the fallback:** not uploaded while live; uploaded as
    before when the socket is down (the app away, no internet, not linked). Removing it waits
    for the connector working everywhere he uses Claude (the PC's `mirar-nota` reads the file).
  - "Claude miró la pág. N" is the app's own message pill at the bottom, the cloud purple for 2 s.
  - OkHttp for the socket (reconnecting and pinging right is not worth hand-writing).
  - `tools/live-check.sh`: the real app (Robolectric) against the real server (`wrangler dev`):
    link, page, marks. Seen failing when the answer's picture key is broken.

- **The connector, designed and its server built** (origen: Juanma, "exprimirle el jugo lo más
  posible", "proponé cosas que no se me hayan ocurrido"; the design is Claude's, his OK pending on
  the app's screens). Whole design: `docs/conector.md`.
  - **A fixed key, not OAuth:** claude.ai's custom connectors take an API key sent in a header
    (Pro plan included). One secret he makes once; no sign-in server to build or to get wrong.
  - **The tablet links with a 6-digit code Claude gives** («vinculá mi tablet»): the key never
    goes to the tablet, and typing six numbers beats pasting a long key on the tablet.
  - **The page is drawn when Claude asks, not uploaded in case:** once the app part is out,
    `ahora.png` and its 20 s uploads go (the card's "Subir la página" with them); the Drive keeps
    the backup. Less battery than today, never stale.
  - **Cheaper reads:** `ver_pagina` takes `zona: ultimo` (only what was written last, for "¿cómo
    hice este paso?") and `pagina` (the page before, instead of downloading `paginas/NNN.png`).
  - **Nothing gets lost while the tablet is away:** what Claude marks waits on the server and
    arrives when Cuaderno opens.
  - **He sees when Claude looks:** the cloud glows purple for 2 s with "Claude miró la pág. 4"
    (a switch turns it off). A green dot on the cloud says connected.
  - **Statements stay on the Drive for now:** a picture through a tool call means Claude writing
    it out in base64, which costs more than the Drive's upload.
  - **His claude.ai preferences shrink:** the Cuaderno paragraph (read on every chat) becomes one
    line, since the tools carry the rules; and `LEEME-claude.md` is no longer read to write.
  - Server: Cloudflare Workers, one Durable Object with a hibernating socket (free plan). Plain
    JS, no MCP library: the protocol needed is small (`server/src/mcp.js`). Tested with
    `node:test` and end to end in the real runtime with a stand-in tablet (`npm run e2e`);
    "Check" runs both, "Connector" publishes from main once the Cloudflare secrets exist.
  - Left for later, not designed: asking Claude from the tablet itself (needs a paid API key, an
    expense to decide with him); push through Google's FCM instead of the socket, only if the
    battery measurement asks for it.

- **Linked means no `ahora.png`** (origen: Claude, after his test "lo miró y escribió sin
  problemas"; he asked to finish everything). Before, the upload stopped only while the socket
  was open, so every resume (a second of "connecting") and every dropped line went back to
  uploading a page nobody would read: Claude asks the connector first, and if the tablet is away
  it says so. Now, while the tablet is linked, nothing goes to `ahora.png`, the card leaves out
  "Mostrarle tu página a Claude", and the top cloud shows the connector's state (green live,
  yellow without a line, grey connecting); a tap opens the card. Unlinking brings the old way
  back. Statements still go through the Drive (`docs/claude-escribe.md`), marks through
  `escribir`. `ahora.png`'s code is kept, not removed: linked it costs nothing, and it is what
  Claude reads if the tablet is ever unlinked (a reinstall, a new tablet).

## 2026-12-03

- **Last polish; the look is closed for a good while** (origen: Juanma, "que quede lo más estético
  y profesional posible así no tocamos la estética hasta dentro de un buen tiempo y puedo avanzar
  con la fase 7"; he likes minimal, modern, professional). What it brings (origen: Claude):
  - Panels, menus, dialogs and the update pill appear with a short fade and rise (170 ms,
    `Ui.reveal`); closing stays instant. Off in tests and when Android's animations are off.
  - A soft light under the finger on tools, chips, menu lines, subjects and covers (`Ui.press`).
  - The ⋯ menu is the app's own floating menu (`Ui.menu`, `Ui.menuItem`, also the page menu's),
    not Android's popup. Messages float in a Nord pill (`Ui.say`) instead of Android's toast.
  - Left out on purpose: dimming the top chips while writing. Moving views as the pen lands
    could add delay to the stroke, and writing comes first.

- **The desk is Nord, and dotted** (origen: Juanma, "lo noto muy negro, puede ser que no es nord?"
  and "quiero los puntos de fondo que propusiste"). `Ui.DESK` was an invented #22262E, darker than
  any Nord tone; it is now Nord's own background (`BG`, #2E3440), with a dot of Nord's muted grey
  every 22 dp (`Ui.desk`, `Ui.deskTile`). The dots stay fixed to the screen while the sheets move:
  the page's tiles are see-through around the sheets and the desk is drawn once under them. Dark
  paper is the desk's colour, so a faint muted line marks each sheet's edge, drawn over the tiles
  (inside them it came out a pixel apart, `TilesTest`); never in the PDF. The dimmed layers behind
  dialogs are Nord's background at 70 %, not black (origen: Claude).

- **Refresh step 4, panels and cards** (origen: Claude, carrying out proposal A). The pages
  panel, its page menu, the cloud card, the restore list, the lasso's Copiar/Cortar/Borrar and the
  library's dialogs float like the rest (`Ui.float`, rounded 16-24 dp, faint edge, shadow).
  Panels with content of their own are solid (`solid = true`): see-through, the ink or the covers
  under them showed among their lines. The ⋯ menu stays Android's own (developer items only).

- **Refresh step 3, the library** (origen: Claude, carrying out proposal A). The subjects float
  in a glass panel on the desk (Papelera at its bottom, as before); the covers are the real
  first page with 14 dp corners, a shadow and the subject's colour down the spine (none in the
  trash); "Cuaderno nuevo" is an accent pill with a glow, "Importar PDF" and "Vaciar" glass
  pills (`Ui.pill`, `Ui.sheet`). A PDF notebook gets a small red PDF tag in the cover's corner.

- **Refresh step 2, the writing screen floats** (origen: Claude, carrying out proposal A). The
  page fills the screen on `Ui.DESK`; the tools are a floating capsule (library/pages, pen,
  highlighter, eraser, lasso · colours · undo, redo) and three chips run along the top (where you
  are, which goes to the library; the page number, hidden with a single page; the actions). The
  whole sheet sits beside the capsule and under the chips (`PageView.chrome`); zoomed or scrolled
  it passes underneath them, and the chrome covers the fast ink (it lives under the window):
  emulator, PC, a line written under the capsule and through the page chip. The desk's dotted
  pattern is left out (cosmetic).

- **The lasso carries across pages and lets the ink reach the sheet's edge** (origen: Juanma,
  "me gustaría poder moverlo entre páginas" and the box hitting the edge before the ink did).
  The limit is now the ink, not the selection box (which may go past the sheet); a drag goes
  up and down the whole notebook, and on dropping it lands on the page under its middle
  (`Lasso.land`), pushed whole onto that sheet if it crossed an edge; the other page is outlined
  in the accent while held there (origen: Claude). Carried over is one undo step
  (`Document.carry`); it goes on top of what that page has, like a paste. Resizing keeps its
  limits. `LassoPagesTest`, `LassoViewTest` (three new), render `fase3-6-entre-paginas.png`.

- **Visual refresh: proposal A, "Flotante"** (origen: Juanma, "el A creo que me copa", from three
  rendered proposals, in the git history: `docs/design/`, until 2026-12-27). The sheet fills the screen; the tools float in a capsule on the
  left; three pills along the top (where, page, actions); Inter; Material Symbols Rounded; the
  library with a floating subjects panel and covers with the subject's colour on the spine.
  The rest is origen: Claude, a suggestion until he sees it on the tablet:
  - Nord stays and its old values never move (saved ink and paper use them; `NordTest`); the
    look adds `DESK`, `GLASS`, `HAIRLINE`.
  - No real blur behind the panels: it would be redrawn under every stroke. Translucent fill,
    faint edge and shadow instead.
  - Nothing goes away or deeper: the actions on the top bar stay there (the UX round of
    2026-12-01 took them out of ⋯); undo and redo go down to the capsule, near the hand. The
    mockup's zoom pill is left out (a new feature).
  - In steps, one PR and one release each: kit, writing screen, library, panels and cards.
  - Inter goes in as a subset (Latin, ~47 KB a weight, regular and semibold); characters it
    lacks fall back to the system font.

- **Claude's layer redraws the page's tiles at once** when it arrives, is hidden, shown or deleted:
  the tiles only noticed ink and pictures, so hiding or deleting showed only after reopening the
  notebook (his report). A new pen stroke on a page with visible marks redraws its area instead of
  being painted on, so the marks stay over the ink. `TilesTest.claudesMarksShowHideAndGoAtOnce`.

## 2026-12-02

- **Claude's deliveries go straight in the notebook's folder as `claude-*.json`** (not a `claude/`
  subfolder): checked on the real Drive that the connector can add files to the app's folders
  (`canAddChildren`) but not change them. The read permission is asked apart
  (`GoogleAccess.forClaude`, "Permitir" in the cloud card), so the page and the backup keep
  working without it. The app looks on opening, turning the page (once per 5 s), tapping the
  cloud, and every 30 s while the pen has been still 5 s; never while the app is closed.
- **Claude's deliveries are positioned in the picture's pixels** (1000 wide, 56 down), not in
  points: Claude places a mark where it sees the writing, the app converts. A delivery counts
  as taken in once, even if undone or unusable, so it never comes back (`Notebook.delivered`).
- **Phase 7, first batch: Claude marks a page and puts a statement in the notebook** (his
  choice from six ideas: margin corrections and the /clase statement as a new page). Designs
  approved on 2026-12-02 (`ClaudeDesignTest`): Claude's things in Nord purple on a layer of its
  own that eraser and lasso never touch, a notice when something arrives ("Ver"), hide or delete
  them from the page menu, the statement as a new page with one grid square of margin (his own
  habit) and the grid free below. He wants it real time both ways, without tapping the cloud:
  the app looks when the notebook opens, on turning the page, and every 30 s while the pen is
  still; faster after measuring the battery.
- **The app will ask to read the Drive (`drive.readonly`, besides `drive.file`)**: with
  `drive.file` alone it cannot see files the Claude connector writes, and the connector cannot
  change the app's. He accepted it with the plan (2026-12-02). The app only looks inside
  `Cuaderno/`; unverified-app limits to be checked when it is added.
- **The ⋮ menu shows the installed version** ("Versión N · buscar actualización"); tapping it
  asks GitHub now and says "Estás al día" or shows the update button. He could not tell whether
  he was up to date when the button did not show.
- **Phase 6 works for him** (Juanma, after trying it: "estoy muy sorprendido y contento por
  esta herramienta"): backup and an exercise across two pages, on the tablet. Restore untried.
- **The updater reads the release page's redirect, not GitHub's API** (found when Juanma saw no
  update button): the API allows 60 anonymous requests an hour per home connection, shared by
  every device and app there; spent (0 of 60 that night), it answered 403 and the app silently
  offered nothing. `/releases/latest` redirects to `/releases/tag/vN` without that limit; the
  APK is `/releases/download/vN/<repo>.apk`. Checked on the emulator against the real GitHub
  with the API spent: the button appeared and v59 downloaded. Enlace and time-tracker have
  their own copies of the old updater and the same problem (origin: Claude): not changed here.
- **Spend as little as possible on what Claude reads, without losing a continued exercise**
  (Juanma: "optimicémoslo lo más posible, pero que estas situaciones no me arruinen"). Pictures
  stop below the last thing written and say "abajo, en blanco" (a PDF page whole); a tap on the
  cloud also backs up the open notebook, so the page before is current; the `mirar-nota`
  skill (dotfiles) reads one page by default, never re-downloads an unchanged one, fetches
  earlier pages only for a continued exercise and a whole notebook only when asked. Width
  stays 1000 px: subscripts must stay legible (origin: Claude).
- **Restoring is from the cloud card only, each notebook by its title** (origin: Claude): no
  date or page count in the list (each would cost downloading its manifest), and no entry in
  the library menu yet. From the Papelera a notebook comes back without subject. One already in
  the tablet (same id) comes as a copy, never over it.
- **The backup runs when leaving a notebook and when the app or library shows** (origin:
  Claude, inside the approved plan): only notebooks whose file changed size or time are read,
  and with none changed no token is even asked for. Background thread priority, so the pen
  keeps the processor. Unused parts go to the Drive's own trash (recoverable 30 days), never
  deleted. The run logic is in `core` (`BackupRun`, tested without Android); the app only
  speaks HTTP (`DriveBackup`) and shows the state.
- **Before any page went up the card says "Ninguna subida todavía: tocá la nube"**, not
  "Cambió: sube en un rato" beside a green cloud.
- **Tapping the cloud sends the page now** (Juanma: 20 s is too long to wait before asking
  Claude). A tap uploads the page in view at once, changed or not; holding it opens the card
  (and a tap does too while off or not connected). The 20 s automatic upload stays: shorter, it
  would upload at every pause mid-sentence. Battery: one upload is a few joules, negligible
  (origin: Claude, an estimate, not measured).
- **Phase 7 is "Claude writes"** (origin: Juanma): phase 6 is reading (the open page, then
  the backup), phase 7 lets Claude edit his notes too; how is decided when it comes. The
  extras move to phase 8. Phase 6 is not finished until the backup is (PRs 2 and 3).
- **Phase 6 slice 2 (the backup) approved** (Juanma, "dale, mandale", after the plan and the
  renders `fase6b-*.png`, `BackupDesignTest`): the card's second block, its states, "Recuperar
  desde el Drive", the Drive layout. Uploads on leaving a notebook or the app, any network;
  deleting in the app moves the Drive folder to `Papelera`, never deletes (origin: Claude,
  shown in the plan). Built in three PRs: core, uploading, restoring.
- **The backup is the file's own parts** (origin: Claude): `NotebookFile` now makes the parts
  and zips them, so the file, the backup and restoring share one writer and one reader. Page
  pictures go in `paginas/` without the accent the design showed: a plain name is safer in
  Drive queries and URLs.
- **The box's overlay is not redrawn while a selection is dragged** (origin: Claude, from a
  measurement): the emulator counted 25 frames a second dragging against 50 moving the page;
  turning the box and the halo off changed nothing, the overlay's redraw on every move did.
  With it gone, 38. Measured with temporary timers, not left in the code.
- **Google Cloud for phase 6 set up on the brain's account** (Claude in Chrome, Juanma's OK):
  project `cuaderno-516522`, Drive API, External consent screen, Android client by package and
  SHA-1 (the app carries no client id). Left in Testing with the brain's account as test user
  until publishing (origin: Claude: no URLs existed to publish with).
- **A home page and a privacy policy on GitHub Pages** (`site/`, deployed by the "Pages"
  workflow), because Google's "Publicar app" asks for both; publishing ends the 7-day
  reconnect of Testing. Plain HTML in Nord, light and dark from the system; text in
  Rioplatense Spanish like the app. The policy states only what the code does: notes on the
  device, `drive.file` and the one picture, the update check to GitHub; contact through
  GitHub issues, no personal email (origin: Claude).
- **Published to production, no brand verification** (Juanma's OK through the extension's
  run): Google asked for nothing more. Brand verification would only show the name and links
  on the consent screen instead of "app no verificada"; not worth it for one user (origin:
  Claude).

## 2026-12-01

- **Phase 6, slice 1 built: the page being viewed, in the Drive for Claude** (origen: the
  approved plan and designs `fase6-*.png`, `CloudDesignTest`; details Claude's). A cloud before
  undo in the top bar opens a card: "Conectar con Google", then a switch, when the page last
  went up and the account. The rule (`core` `ShowRule`): 20 s after the last change, 5 s on a
  page turned to, at once on leaving; one wake-up at a time, a failure waits for the next of
  those moments. What goes up: `Cuaderno/ahora.png` at the top of "Mi unidad" (the
  `drive.file` permission cannot write inside `Vault`), always the same file replaced, the page
  1000 px wide on light paper under a line naming it. Google's authorization from Play services
  (`play-services-auth`, +1.9 MB); the Drive calls are plain HTTP, no Drive library. A
  permission taken back turns it off; connecting that fails says so.
- **Phase 6 direction: the Drive, the page being viewed, then the backup** (origen: Claude's
  proposal, Juanma: "me parece bien"; the detail is in `plan.md`, "Fase 6: dirección
  acordada"). He studies in Claude Code cloud sessions from any device, so the path is the
  brain's Drive through claude.ai's connector, not the PC nor Enlace. Checked that day: a PNG
  put in the Drive comes back through the connector's download as an image Claude sees; its
  text read is empty. Battery is the constraint he named: uploads only on change, on leaving a
  page and after ~20 s of a still pen, never on a timer or in the background, with a switch.
- **Phase 5 (text boxes, handwriting search) set aside** (origen: Juanma: "no creo usar ninguna
  de esas funcionalidades", he says if he needs them). Claude's proposal, kept for then: a "T"
  tool with boxes taken by the lasso and exported as real text (format 5); ML Kit's on-device
  ink recognition in Spanish, only changed pages, a while after writing stops, kept as a
  rebuildable search index; search in the library and in a notebook. First a small test of
  his handwriting with a pen recording. Next after phase 4 is his call.
- **The PDF's own index (phase 4, slice 4)** (origen: the approved design, "Todas · ★ · Índice";
  details Claude's). A third tab in the pages panel, an index icon (the word did not fit the
  panel's width), only in a notebook with a PDF. It lists the PDF's bookmarks read with PdfBox,
  three levels deep at most, indented, each with the notebook page it opens; a tap goes there.
  Bookmarks follow pages moved or added, and leave out a page sent to the trash. With no
  bookmarks it says so and points to the star. Nothing is stored: read again when the PDF
  pages change, off the main thread.
- **The index marks where the reader is** (origen: Claude, found on the emulator): the line
  opening the nearest page at or before the one shown (of several on that page, the last,
  usually the deepest), moved as the page changes. The tabs' pills are narrower (10 dp each
  side, 4 dp apart) so the third fits the 176 dp panel.
- **Releases are signed on GitHub** (origen: Juanma, "no voy a hacer nada en esta pc", option 1
  of two). The key goes to two repository secrets, `CUADERNO_KEYSTORE` (the .jks in base64)
  and `CUADERNO_SIGNING_PROPERTIES`; the "Release" workflow writes them to the runner, runs
  `tools/release.sh` and deletes them. Replaces "the key never leaves the PC": the risk taken
  is that whoever controls his GitHub account can sign an update. A new key was ruled out:
  the tablet would have to uninstall the app, losing its notebooks.
- **A top bar over the writing screen** (origen: Juanma, to reach the app's main screen
  without leaving; the layout is Claude's). Left: "‹ Materia · Cuaderno" (only the notebook's
  name when it has no subject); a tap opens the library on that subject. Right: "pág. n / N"
  (hidden with one page) and the day's actions, which leave the sheet's corner. The left bar
  loses its library button and starts with the pages. Renaming the notebook from the bar, in
  the design, is not done: the library already renames.
- **Daily actions as icons, top right** (origen: Juanma, "me molesta tocar los 3 puntos"; the
  layout is Claude's). A floating row over the page's top right corner: undo, redo, insert
  picture, paste (in the middle of what is in view), export to PDF, light or dark paper, ⋯.
  The ⋯ keeps only recording and fluency. Undo and redo leave the left bar, which keeps the
  tools and colours. The update button moved under the row. They live in the top bar (below).
- **A finger's tap takes a picture** (origen: Juanma; the rules are Claude's). A single finger
  down and up within 0.3 s and without moving takes the top picture under it, with any tool;
  a finger resting longer (a palm) takes nothing, and fingers still never write. It is then
  moved or sized like any selection. If the pen or highlighter was in hand, the pen touching
  the page away from it lets go and writes that same stroke, and the bar shows the pen again;
  a tap on nothing lets go too. A tap inside a lasso or rectangle selection does not change it.
- **Rectangle select, two ways** (origen: Juanma; the rules below are Claude's). The selection
  tool starts as a rectangle; tapping it again switches to the loop and back (icon: a dashed
  rectangle or the loop). Which way is decided by left or right only: **dragged right** it is
  a plain blue line and takes what is mostly inside (the loop's rule, through
  `Lasso.rectangle`); **dragged left**, up or down, it is dashed green with a see-through
  green fill and takes any stroke whose line, counting its width, touches it, and any picture
  that overlaps it (`Lasso.touching`). Those take a green halo. The box after taking stays
  blue. Not remembered between openings: it starts as a rectangle.
- **A taken stroke carries a halo** (origen: Juanma, "como en Samsung Notes"; the look is
  Claude's). Its own line 3 dp wider on each side, under it, in the box's blue at about half
  see-through; while dragged too. Drawn in `scene` over the tiles with the taken strokes
  again on top, so the tiles are not redrawn to take or let go. Pictures get none: the box
  already frames them. The green for "touch" mode comes with the rectangle.
- **A round of UX, approved as a whole** (origen: Juanma asked for all six; the designs are
  Claude's, https://claude.ai/artifact/MW7JawDCRCYEkEjKvbRMim; he said "mandale", and judges
  with use). One change and one version each, in this order: (6) the selection's box and ink
  moving together; (3) a coloured halo on each taken stroke, light blue, green in "touch" mode;
  (2) a rectangle select, the default, the lasso kept as an option on a second tap: dragged
  down-right it takes what is inside (the lasso's "mostly inside" rule, Claude's pick: he did
  not answer), dragged up-left it shows a translucent green fill and takes anything it touches;
  (4) a short finger tap on a picture takes it to move and size (a resting palm takes nothing);
  (5) icons instead of the ⋯ menu: undo, redo, insert picture, paste, export, paper, top right
  (Claude's pick), ⋯ keeps only fluency and recording; (1) a thin top bar "‹ Materia ·
  Cuaderno" that goes to the library, replacing the bar's library button.
- **The selection's box is drawn with the dragged ink** (origen: Juanma, "un toque lento").
  The box was an ordinary view while the ink is on the SurfaceView's layer, so during a drag
  one was a frame ahead of the other. Now, while lifted, the box and its handles are drawn in
  `scene` with the ink; at rest it stays in `Marks`.

## 2026-11-30

- **Favourite pages (phase 4, slice 3), format 4** (origen: the approved design, "Todas · ★ ·
  Índice"; the details are Claude's). A page is starred from its menu in the pages panel
  ("Marcar como favorita", "Quitar de favoritas"); its number shows a small star; the ★ tab lists
  only starred pages, a tap goes there, and pages are not dragged while it shows (moving needs
  all in view). With no star the tab says how to mark one. One undo step, like any change; a
  duplicate keeps the star. The file: `favourite: true` on the page, format 4 only while some
  page has one, so a notebook without stars still opens in v37.
- **A blank last page with a star is kept** (origen: Claude, found on the emulator). Since v23
  a blank last page is left out on opening (the leftover of old notebooks): a starred one
  vanished with its star. Now only a blank last page without a star is left out, in `Document`
  and in the library's page count.

## 2026-11-23

- **The updater shows its progress and survives leaving the screen** (origen: Juanma reported
  "toco actualizar y se queda en bajando y no pasa nada"; the fix is Claude's). The button
  reads "Bajando… N %"; the APK is written to a `.part` file renamed only when whole, and kept
  as `update-v<N>.apk`, so a second tap or a return to the app reuses it ("Instalar · vN")
  instead of downloading again; a tap during a download is ignored; a server silent for 20 s
  fails with a message instead of waiting forever. Why: on the emulator the old updater
  worked with a fast network, so the tablet's hang is a guess (origen: Claude): the APK grew
  to 12 MB with PdfBox (v31) and a slow Wi-Fi showed no sign of life, and Android refuses to
  open the installer from an app that left the screen during the download, silently.
  Enlace's copy of `Updater.kt` still has the old behaviour.

- **Hold a finger to paste, there** (origen: Juanma, "no me gusta ir a los 3 puntitos y tocar
  pegar imagen; me gustaría mantener y que ahí me aparezca pegar"; the details are Claude's).
  A finger held still on the page for half a second shows "Pegar" just above it (below when
  there is no room), with a buzz, when something is copied; it pastes centred on that point,
  on the page under it. What is pasted is the newer copy: the lasso's "Copiar", or what
  another app put on Android's clipboard after it (compared by the clipboard's own time,
  which Android gives without the app reading the clipboard). "Pegar imagen" leaves the ⋮
  menu. A finger that moves, a second finger or the pen cancels it, and any touch puts the
  "Pegar" away. The pen is left out: holding it still already tidies a stroke.

- **A selection dragged to an edge moves the page** (origen: Juanma, "cuando me acerco a los
  bordes, yo pueda empezar a moverme... pero que no me deslice por error"; the numbers are
  Claude's). Held within 56 dp of an edge of the screen for 0.4 s, the page moves that way,
  faster the closer to the edge (up to 900 dp a second), and what is dragged keeps following
  the pen or finger. Passing by an edge does nothing, and leaving it starts the wait over. The
  page stops where the selection cannot follow (the sheet's end): moving to another page is
  still cut and paste. Works for moving and for resizing by a corner.

- **A new page needs the pull held** (origen: Juanma, "si scrolleo de más, sin querer, creo una
  página nueva... que tenga que mantener unos 2 segundos"; 1.5 s and the look are Claude's).
  Pulled far enough, the ring round the "+" fills while the finger stays (it says "Mantené
  para agregar una página"); full, it turns solid, the tablet ticks, and letting go adds the
  page. Let go earlier, nothing happens. A small tremble does not restart it. The time is
  one number (`PULL_HOLD_MS`).

- **Zooming out goes past the full width** (origen: Juanma, "que pueda hacer un poquito más de
  zoom out"; the limit is Claude's). The sheet now stays as small as a whole page on the
  screen (lying down, about half the width), and never under three quarters of the width
  (standing up, where a page already fits at the full width). Pinched smaller, it springs back
  to that, no longer to the full width. Zooming out further is one number (`SMALLEST`).

- **Pictures from the clipboard and the gallery** (origen: Juanma, "copiar y pegar imágenes
  del portapapeles, o de la galería", to start using the app; the details are Claude's). The
  ⋮ menu has "Pegar imagen" whenever Android's clipboard holds something: an image copied in
  another app (Chrome's "Copiar imagen", a screenshot, the Gallery) is read only when tapped
  (Android then shows its "pegó desde el portapapeles" notice, as it should) and goes on the
  page exactly as one inserted does (upright, at most 1600 px, JPEG, taken with the lasso).
  Copied text is not pasted: a page has no text; it says "Lo copiado no es una imagen".
  "Insertar imagen" now opens Android's photo picker (the gallery grid, no permission) on
  Android 13 and later, the file picker before that or if the photo picker will not open; the
  file picker reached Drive and other folders, the photo picker shows what the gallery shows.
  The lasso's own "Copiar"/"Pegar" stay inside the app (strokes are not an image); copying a
  selection out to other apps as a picture is not done.

## 2026-11-19

- **Export keeps the PDF as it came (phase 4, slice 2)** (origen: the plan, "probar
  PdfBox-Android"; details Claude's). A notebook with an imported PDF goes out through PdfBox
  (Apache 2.0, the Android port, `PdfWithInk.kt`): each PDF page is copied as it was, so its
  text stays text (searchable, sharp at any zoom, small), and what was written on it is added
  on top as vectors, the same paths as on screen (round, constant width, the highlighter
  see-through under the ink, pictures under both); the notebook's own pages go in between, as
  vectors on the light paper. Turned pages (`/Rotate`) and crop boxes are followed. Always on
  light paper: a PDF is white. A PDF locked against changes still opens (its user password is
  empty) and goes out unlocked. Notebooks without a PDF export as before (Android's
  PdfDocument), untouched. Cost: the APK goes from 8.5 to 18 MB, with BouncyCastle left out
  (14 MB more; it only serves PDFs locked with certificates). Shrinking the release build
  (R8) would cut it, with its own risk: not now.
- **Phase 4 approved; first slice: import a PDF and write on it (format 3)** (origen: Juanma,
  "Sí, mandale", for the four proposals; the details are Claude's). "Importar PDF" beside
  "Cuaderno nuevo" opens Android's file picker (no permission); the PDF becomes a notebook
  named like its file, in the subject shown, one page per PDF page at that page's size, and
  opens. The PDF is drawn by Android's own reader (`PdfRenderer`, free, no library) only where
  it shows and at the zoom it is shown, so text stays sharp zoomed in; it is drawn into the
  page's tiles once and pen strokes are painted on top without drawing it again (writing on a
  PDF costs what writing on paper does). On dark paper it is inverted with its hues kept (white
  → the dark sheet, black → light; a red figure stays reddish), so the ink's colours work the
  same. A PDF Android cannot read shows plain paper and keeps the ink. The file keeps the PDF
  inside (format 3, `format.md`), stored without compression. Export takes PDF pages even with
  nothing written, as pictures at 216 dpi under the ink (the text stops being text): keeping it
  as text is the next slice. Robolectric has no PDF reader, so the tests use a stand-in behind
  `PdfPainter.Reader`; the real reader was tried on the emulator. Not yet: a password-protected
  PDF only says it could not be opened; a big PDF is copied whole on every save (fine for a
  guide of a few MB, to measure with a real one).
- **Phase 4 proposals as rendered images** (origen: Claude, waiting for his OK;
  `PdfDesignTest`, run by `tools/screens.sh`). 1: "Importar PDF" beside "Cuaderno nuevo"; an
  imported PDF is a notebook in the subject shown, its cover the first page, "PDF · N páginas".
  2: each PDF page is a sheet the size of the PDF's page, written on with every tool as usual
  (the page shown as an image under the ink in the mock; built, the PDF itself is kept and
  drawn with Android's `PdfRenderer`). 3: the pages panel gains "Todas · ★ · Índice"; a page is
  marked from its menu and the star filters to the marked ones. 4: "Índice" lists the PDF's
  own bookmarks, a tap jumps there. Export keeps the menu's "Exportar PDF", now with the PDF
  under the ink. Proposed order: import and write on it, then export, then favourites and index.
- **Pictures on a page, format 2 (third slice of phase 3)** (origen: the approved design, ⋮
  "Insertar imagen"; the details are Claude's). Android's own picker (no permission for the
  app); the image is turned upright from its EXIF, no longer than 1600 px, JPEG 88 (a board
  photo stays readable, a picture costs some hundred kilobytes, and every save rewrites the
  file). It lands in the middle of the view, at most 70% of the sheet's width, taken, with the
  lasso in hand: it moves, resizes by a corner, copies, cuts and deletes like ink, and a loop
  takes it when its middle is inside. It sits on the paper, under all ink (to write on a photo).
  The file: format 2 adds `pictures` to a page and the image in `attachments/`, named by its
  content; a notebook with no picture is still written as format 1 so older apps open it
  (`format.md`). Each picture carries its bytes in memory, so duplicating a page, the trash and
  pasting elsewhere keep it (a test sends a page with a picture to the trash and back). Every
  place that built a page by hand now copies it (`withId`, `withPaper`): a new field would
  otherwise be dropped silently there. Not yet: a picture's own colour or crop; pictures in
  the PDF come from the same drawing code as the screen, not checked on an exported file.
- **The lasso, second slice: size, colour, copy, cut, paste** (origen: the approved design; the
  details are Claude's, to confirm on the tablet). A handle at each corner of the box: pulling
  one makes what was taken bigger or smaller with the same proportions around the opposite
  corner, its line width too, as a picture grows (Samsung Notes does the same); never smaller
  than 4 points nor out of the sheet. A colour in the bar with something taken recolours its ink
  (the highlighter keeps its colour unless nothing else was taken), and the bar rings that
  colour; with nothing taken a colour goes back to the pen, as before. While the lasso is in
  hand the bar shows the pen's colours. "Copiar" and "Cortar" keep it in the app (not Android's
  clipboard, which carries text) until "Pegar", an accent chip at the top while the lasso is in
  hand, on any page or notebook; pasting puts it in the middle of what is in view, taken, and
  "Pegar" goes (until the next copy). Each change is one undo. The clip dies with the app: it is
  never the only copy of a note (Cortar's ink is in the undo history and the saved file until
  it is pasted or the app closes; origen: Claude, worth a thought if he loses something this way).
- **Phase 3 approved as designed** (origen: Juanma, "Sí, mandale", seeing `fase3-*.png` from
  away from home; he cannot try builds until he is back, so slices ship one after another and
  he tries them together). Three slices, one PR each, as proposed.
- **The lasso, first slice: take, move, delete** (origen: the approved design; the details are
  Claude's). A bar button after the eraser. The pen draws a dashed loop; on lifting, the strokes
  of that page with more than half their samples inside are taken (`core` `Lasso`, even-odd, the
  loop closing itself). A dashed box goes round them with "Borrar" above (below if there is no
  room). Pen or one finger on the box drags it; a second finger turns it into a zoom and leaves
  the selection where it got to; the pen landing while a finger drags puts it back (the palm,
  as with scrolling). While dragged the strokes are drawn on their own over the notebook without
  them, so the kept pictures are drawn again once, not every frame. The box cannot leave its
  sheet (ink pushed off would be saved but never seen). Moved strokes keep their place in the
  page's order (a highlighter stays under the ink); moving and deleting are one undo each. Any
  other tool, undo, redo or Android's back lets go. Not yet: corner handles, colour, copy, cut,
  paste (slice 2). On light paper the dashes are the deep blue: the light one was lost (seen on
  the emulator). Found on the emulator, not by the tests: tapping "Borrar" did nothing (the page
  took the rest of the tap); the test now taps through the page, in a window.

## 2026-11-18

- **Phase 3 (lasso): proposal as images, waiting for his OK** (origen: Claude; started at his
  "sigamos" after v24, while he tries phase 2 in class; he was asked whether PDFs (phase 4)
  matter more and did not say). `LassoDesignTest`, `tools/screens.sh`, `fase3-*.png`, dark paper:
  1. A lasso button in the bar, after the eraser. With it the pen draws a loop; a stroke is
     taken when most of it is inside, so a loop that grazes a word does not take it or leave it
     half.
  2. Taken: a dashed box with a handle at each corner, and "Copiar · Cortar · Borrar" above.
  3. Pen or finger dragging inside the box moves it; a corner makes it bigger or smaller (same
     proportions); a colour in the bar recolours it. Each is one undo.
  4. After "Copiar" or "Cortar", a "Pegar" button over the page, on any page or notebook, until
     used; it pastes in the middle of what is in view, taken, to drag into place.
  5. A picture (a photo of the board, a screenshot) from the menu (⋮ "Insertar imagen"),
     placed taken, moved and sized like ink. Needs format 2 (pictures on a page).
  Slices, one PR each: lasso, move and delete; size, colour, copy and paste; pictures.
  Shapes (also phase 3 in the plan) wait for what feels odd about holding the pen still.

- **The trash (third slice of phase 2)** (origen: the approved design, "Papelera" at the bottom of
  the subjects and "Mandar a la papelera" in a page's menu; 30 days was recommended with it and
  approved; the rest is Claude's). A notebook goes from its edit form (hold its cover), a page
  from its menu in the pages panel; neither asks, since it comes back. The trash lists them as
  covers with the days left; tapping one offers "Recuperar" (to its subject or its place in its
  notebook) or "Borrar para siempre", which asks, as "Vaciar" does (plan: deleting asks). At 30
  days they go when the library opens. Kept beside the notebooks, format 1 plus a note each
  (`docs/format.md`). The only page of a notebook cannot go (the notebook can). A page is in the
  trash before it leaves the notebook; undo brings it back to the notebook and leaves the trash
  copy, so restoring that copy too would make two (nothing lost; origen: Claude). With the last
  notebook in the trash, the app opens the latest changed one, not a new empty one.

- **Pages are added by pulling past the last one, never by writing** (origen: Juanma: "tenés
  naturalmente una página y si scrolleo para abajo... sigo subiendo y me aparece... se va a
  agregar una nueva página", as in Samsung Notes; the details are Claude's). Replaces "writing on
  the last page adds the next" (2026-11-14), which also put a page he never asked for in the
  pages panel. One finger past the end: the notebook follows at half the finger, a "+" and
  "Tirá para agregar una página" show below it; at 96 dp the "+" fills and says "Soltá…"; letting
  go there adds a blank page like the last one (one undo) and goes to its top, earlier it
  springs back. Two fingers (zooming) and the pen never pull. The blank page earlier versions
  kept at the end is left out when a notebook opens (it holds nothing); so is a blank last page
  added now, if the notebook is closed before writing on it (origen: Claude). Emulator: both
  stages and the new page seen.

- **Another paper redraws the whole sheet** (origen: Juanma, v21: changing the paper "funciona
  horrible", it showed only after scrolling and not on the whole page). The kept pictures of the
  page (tiles) were only drawn again where a stroke changed; a new paper changes none. Now a
  page whose paper changed is drawn again whole (`TilesTest.anotherPaperShowsOnTheWholePageAtOnce`,
  seen failing before the fix). Emulator: squared and dotted show at once, without scrolling.

- **The pages panel (second slice of phase 2)** (origen: the approved design; the details are
  Claude's). A bar button (second, under the library) opens the pages as thumbnails over the
  left of the page, so the sheet does not shrink or move; the page in view has a ring. Tap one
  to go to it; hold one for "Página nueva después", "Duplicar" and its paper; hold and drag to
  move it (the others step aside to show where it lands). Each is one undo. The blank page
  always waiting at the end is not listed, as the library does not count it. "Mandar a la
  papelera" waits for the trash (third slice): deleting a page with only undo, which dies with
  the app, could lose notes. Thumbnails are drawn on their own thread, only while the panel is
  open, kept for pages that did not change, and follow the writing 0.8 s after the pen stops,
  never on each stroke (writing comes first). The paper's lines in a small picture are at least
  a pixel wide, or ruled and squared looked the same (also the library's covers). Tried on the
  emulator: the menu came out at the top over the panel (measured on a hidden layer), fixed.

## 2026-11-17

- **Phase 2 approved as designed** (origen: Juanma: "si está bien, mandale"). Built in three
  slices, one PR each: notebooks and the library; the pages panel; the trash.
- **Notebooks and the library (first slice)** (origen: the approved design; the storage is
  Claude's). A subject is a folder and a notebook a file in it, so moving one is moving a file
  and the notebook format stays 1; `library.json` keeps colours, order and the last notebook,
  and is rebuilt from the folders if lost (`docs/format.md`). The app still opens on the last
  notebook; the bar's new top button goes to the library, Android's back from the library goes
  back to it. His notebook (`cuaderno.cuaderno`) stays where it is, under "Sin materia", until
  he renames or moves it (hold its cover). New pages keep the paper of the last page. The cover
  is the first page, framed (dark paper on the dark library had no edge); the paper samples in
  the form are always light, to show the pattern. Tried on the emulator: the keyboard covered
  the form's papers and buttons, so the form no longer opens it by itself and Enter or ✓ only
  put it away. Not in this slice: the trash (deleting a notebook), the pages panel, the "+" for
  a subject inside the form (subjects are made from the list). The library reads every
  notebook's first page on the main thread: fine for tens of notebooks, to move off it if it
  ever shows (origen: Claude).

- **Phase 2 (notebooks): proposal as images, waiting for his OK** (origen: Claude; started at
  his "sigamos" after v18). `NotebooksDesignTest`, `tools/screens.sh`, `fase2-*.png`:
  1. The library: subjects down the left (each with a colour and a count, "Todos", "Materia
     nueva", the trash at the bottom), the open subject's notebooks as covers (the first page,
     drawn by `Render`), "Cuaderno nuevo" top right.
  2. A new notebook: name, subject (chips), paper (grid, ruled, dotted, blank; a corner of each
     enlarged so the pattern shows). Grid chosen to start.
  3. The pages: two new buttons at the top of the bar, back to the library and the pages panel.
     The panel opens over the page (the sheet does not shrink or move), thumbnails one under
     the other, the current one ringed. Holding a page: new page after it, duplicate, its paper,
     to the trash. Dragging it reorders.
  Recommended with it (origen: Claude, to confirm): the app keeps opening on the last notebook,
  fast at the start of a class; the library is one tap away. Deleted notebooks and pages go to
  the trash for 30 days. Today's notebook becomes the first one, he names it and picks its subject.

- **The notebook is kept drawn, in 512-pixel pictures (tiles)** (origen: plan phase 1; the
  design is Claude's). Measured first on the emulator (host GPU, finger scroll, "Medir
  fluidez", five A4 sheets from `DenseNotebook`): an empty page 60 frames a second, 1500
  strokes a sheet 23 (worst frame 41-50 ms), 5000 strokes 10-12 (99-123 ms): every frame drew
  every visible stroke. With the pictures: 60, 59-61 (worst 4-20 ms) and 54-60 (3-57 ms, the
  slow one while new pictures come into view). The pictures are at the exact zoom, so
  nothing is blurred at rest. A new pen stroke is painted onto the pictures it touches;
  anything else that changes a page (eraser, undo, redo, a highlighter, which goes under the
  ink, a new page) draws the pictures over that area again, found by comparing the page's
  strokes before and after by identity. While the zoom changes, the old pictures are shown
  stretched; once it stops, the sharp ones are drawn at most 6 ms a frame, and where nothing
  stretched covers, the strokes are drawn directly as before. Each picture is drawn 8 px
  wider all round and only its middle shown: the smoothing at a canvas's edge loses ink and
  left a faint seam where a stroke crossed between pictures (found by the tests). Pictures
  sit on whole pixels (up to half a pixel from before, invisible). At most 48 kept (about
  53 MB), least recently shown first out. Also faster lifting the pen on a full page, which
  redrew everything before (origen: Claude, reasoned, not measured: the next stroke's first
  pieces wait for that redraw).
- **No partial eraser** (origen: Juanma: "no la uso nunca"). The stroke eraser stays the
  only one; phase 1 no longer includes it.

- **Highlighter** (origen: plan phase 1; the look is Claude's, shown to Juanma as renders).
  A tool between the pen and the eraser, with its own five colours (Nord yellow, green,
  frost, purple, orange) and three widths (about 2, 3.5 and 5 mm; 3.5 to start, a grid
  square is 5 mm). Each tool remembers its own colour and width. Round tip, fixed width
  like the pen. It is see-through (65 % on light paper, 40 % on dark, where more washes
  the ink out) and drawn **under** the ink, so letters stay sharp, as on paper. The file
  keeps the colour opaque with tool 1 (format unchanged: it already had the tool).
  While writing, the stroke goes to the front buffer opaque and the whole front layer is
  shown see-through (`SurfaceControl` alpha): see-through pieces would darken where each
  overlaps the last. Live it shows over the ink; on lifting, under it. Holding the pen
  still straightens a highlight too. Not in: a chisel tip, ink-aware snapping to a row.

- **Holding the pen "feels odd, it can be improved"** (origen: Juanma, on v14, without
  details yet). Left as it is for now, at his word ("sigamos"); what is odd is to be asked.

- **Hold the pen still to tidy a stroke** (origen: Juanma asked for it; the details are
  Claude's, to confirm on the tablet). With the pen down, still (within 4 dp) for 0.6 s at
  the end of a stroke, a stroke that clearly is a straight line becomes one between its
  ends, and one that goes once round and closes becomes a round circle. It shows clean at
  once, pen still down; lifting keeps it. A line already straightened follows the pen by
  its end until lifting (to aim it); a circle stays put. Anything that is neither (an arc,
  a C, a long oval, a zigzag, twice round, a tick under 10 pt) is left as written: a wrong
  guess is worse than none. One undo removes the shape. `cuaderno.core.Shapes` does the
  recognising; the circle is the least-squares fit to all the samples (Kåsa), not the middle
  of the bounds, which a wobble on one side shifts. The file keeps only the clean stroke.
  Ellipses, rectangles, arrows and snapping angles are not in: they wait for how he uses
  this (and the idea of drawing circuits and block diagrams faster, plan section 3).
- **The emulator lives in `~/.cache/cuaderno-emulator`** (origen: Claude), not in the
  session scratchpad: `/tmp` has a ~3 GB quota per user and the Android 34 image unpacks to
  over 4 GB. Outside the repo and the PATH; delete the folder to remove it.
  `tools/emulator.sh` installs it, boots it at the tablet's size and opens the debug APK.

## 2026-11-16

- **Fluency settled on the tablet with v11** (origen: Juanma: "va re fluido", the readout
  shows 90 frames per second at 90 Hz, now and then slightly less). The redraw through the
  library is enough for now; tiles wait until notebooks get long.

- **"Not as fluid as Samsung Notes" when the page moves** (origen: Juanma, on v10). Not
  measured on the tablet, so the cause is a guess (origen: Claude) and three cheap things
  went in: the window asks for the screen's fastest mode (a surface fed irregularly can be
  left at 60 Hz); a stroke's path is built once, not on every frame; strokes off screen
  are skipped. Menu, "Medir fluidez", shows frames per second, the slowest frame and the
  screen's rate while the page moves: **his numbers decide the next step**. If frames stay
  well under the screen's rate, the redraw through the library is the limit and the page
  needs cached tiles or an ordinary view for the settled notebook.

- **What Juanma noticed using v9 next to Samsung Notes, and what was done** (origen: Juanma):
  - Zoom out follows the fingers below the screen's width (down to half) and springs back
    to the full sheet on release. Zoom in stays.
  - The page coasts after a flick instead of stopping dead (`OverScroller`, one step per
    frame, nothing running once still); a touch stops it.
  - The eraser shows a circle of the size it rubs out, while rubbing and while the pen
    hovers with the eraser on. It is an ordinary view above the page, not the front buffer.
  - The widths panel closes when the pen touches the page.
  - Full screen: the status bar and the gesture line are hidden; a swipe from the edge
    shows them for a moment.
  - **Later, asked for**: hold the pen still at the end of a stroke to turn it into a
    straight line or a clean circle (shape recognition). He said it can wait.

- **Paper is light by default, dark by choice** (origen: Juanma: light is what he is used
  to, and he wants to be able to choose). Menu, "Papel oscuro / Papel claro"; an app
  setting, not part of the file. Plain ink follows the paper (near-black on light,
  near-white on dark) when shown; the file keeps the colour written. The PDF comes out on
  the paper in use. The tool bar stays dark. This replaces "dark by default" below.

- **Writing screen: layout C, tools down the left edge** (origen: Juanma: it is how he has
  Samsung Notes). The title, page number and widths that do not fit go elsewhere: widths
  open by tapping the pen in use.
- **Pages are A4** (origen: Juanma: what he always used, and it exports cleanly to PDF).
  The notebook is A4 sheets one under the other; writing on the last adds the next (replaced
  2026-11-18: pulling past the last one adds it).
- **The line has a fixed width; pressure is not drawn** (origen: Juanma: he turns pressure
  off in Samsung Notes). Pressure, tilt and time are still stored with each sample.
- **Paper: dark, squared, by default** (origen: Claude; he did not answer dark or light).
  The colour is the app's, not the file's: format 1 stores the pattern only. An exported
  PDF comes out dark too; a light export for printing is open.
- **The pen writes; fingers move and zoom** (origen: Claude, he did not object). A finger
  that lands while the pen is down is the hand and is ignored until it lifts; a finger
  drag that the pen interrupts is put back.
- **`CanvasFrontBufferedRenderer`, not `LowLatencyCanvasView`** (origen: Claude, found on
  the emulator). The second keeps one image and only adds to it: nothing redraws on undo,
  erase or scroll. The first has two layers (stroke in progress in front, the notebook
  behind). So the bench's "Baja latencia" in v5 could not show undo or the eraser; its
  writing delay, which is what was compared, came from the same front-buffer path.
  Redraws of the notebook are limited to one per frame and one in flight: the library
  stalls when every finger sample asks for one.
- **Phase 1, first slice shipped**: pen, eraser by stroke (tool, pen button, eraser end),
  undo/redo, move and zoom, autosave, PDF export. Not yet: highlighter, partial eraser,
  rendering cache for long notebooks (every redraw draws all visible strokes).

- **Engine chosen: our own stroke through the front buffer ("Baja latencia")** (origen:
  Juanma, on Claude's recommendation). Jetpack Ink and "Clásico" leave the app in phase 1.
- **Battery** (origen: Juanma): the app may spend what writing needs, but nothing
  exaggerated; to be watched as it grows. For whoever builds (origen: Claude): draw only
  when there is input, no work while the pen is still, no wake locks, nothing in the
  background, autosave on a pause in writing instead of a fast timer.
- **Fingers after the pen** (origen: Juanma, observed on v5): once the pen has come near,
  fingers and palm no longer write, even with the pen away. That is the bench's palm
  rejection, on purpose. In the writing screen (origen: Claude, to confirm) the pen writes
  and fingers only move and zoom the page; "write with a finger" would be a setting.
- **Writing screen: three layouts proposed as images** (`DesignTest`, `tools/screens.sh`):
  A bar on top, B floating pill, C bar on the left; plus A on light paper for the open
  paper decision. Waiting for his pick.

- **Bench result on the tablet (v5)** (origen: Juanma): he cannot tell the three engines
  apart by feel. By the delay each shows, "Baja latencia" is lowest, then Jetpack Ink, then
  "Clásico". The figures themselves were not written down.
- **Recommended engine: our own stroke through the front buffer ("Baja latencia")** (origen:
  Claude, waiting for his OK). With feel tied, the measured delay decides, and it also keeps
  the drawing path ours: testable without a device (Jetpack Ink's native code does not load
  in the tests), no dependence on a non-public probe, strokes already in our own model. The
  cost is writing the partial eraser and the lasso geometry ourselves, in `core`, with tests.
  Caveat: the two delays are not measured at exactly the same point; slow-motion video is
  the tie-breaker if it ever matters.

- **Public GitHub repo created** (origen: Juanma, "sí, creá el repo"), for the updater.
  Signing key generated in `~/.config/cuaderno/signing/`: losing it means reinstalling.
- **Phase 0 started without the plan being formally approved** (origen: Juanma, "quiero que
  encares el proyecto"). The four open decisions of `plan.md` section 10 are still his.
- **Built by Fable in this session**, not by another model as the plan assumed (origen:
  Juanma asked this session to do it). The plan's working rules stay.
- **Three engines on the bench, not two** (origen: Claude). "Clásico" is Enlace's board
  stroke unchanged: the one he said feels like Samsung Notes, so it is the bar. "Baja
  latencia" is the same stroke through the front buffer (`LowLatencyCanvasView`). "Jetpack
  Ink" is `androidx.ink` 1.0.0 with motion prediction. Our own front-buffer engine does not
  predict: drawing guessed points into a buffer that cannot be erased leaves marks until
  the stroke ends. If he prefers it, prediction is the next thing to try there.
- **The delay shown is each engine's own**: pen sample to drawing calls finished. It leaves
  out the display, so it compares engines and is not what the eye sees. For Jetpack Ink it
  comes from the library's latency probe (`LatencyData`, the render helper's
  `finishesDrawCalls`), which is not public API: bench only. The number
  that counts is slow-motion video of pen against ink (plan, "Se mide").
- **Versions**: Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21 (what `androidx.ink` 1.0.0 was built
  with), compileSdk 35, minSdk 29. `androidx.ink` 1.0.0 stable, not the 1.1.0 alphas.
- **Three modules** (origen: Claude). `core` is plain Kotlin (model, file format, pen
  recordings): no Android, tests in seconds. `kit` is what his Android apps share (Nord `Ui`,
  `Updater`). `app` is the Android app.
- **`kit` is still a copy** of Enlace's `Ui.kt` and `Updater.kt` (the updater now takes the
  repo as a parameter). The plan says to stop copying; making it one shared library means a
  new repo and changing Enlace and Bitácora, which is his call (new remote). Until then the
  module boundary keeps the copy in one place, ready to move out.
- **File format 1 written and tested before any screen saves** (`format.md`). Strokes are
  binary inside the zip, not JSON: a page of 5,000 strokes is about half a million samples.
- **Pen recordings** are a text file (`cuaderno.core.Recording`). The only one so far is
  synthetic; a real one from the tablet replaces it as the reference.
