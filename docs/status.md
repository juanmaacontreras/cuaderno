# Status

Updated: 2026-12-24. Read with `CLAUDE.md` at the start of a session; update at the end.

## Where it is

**The look of all his apps (decisions 2026-12-24): light-blue accent, Lucide's line icons, pill buttons,
new app icon. Only colours, drawings and corners changed, nothing in how it writes. Not seen on the tablet yet.**

**Visual refresh, proposal A "Flotante" (decisions 2026-12-03), in steps: 1 kit (Inter, icons, `Ui.float`/`floatingColumn`/`chip`/`divider`, glow on the tool in use) built; 2 the writing screen (floating capsule and chips) built, emulator-checked (v72); 3 the library and 4 panels
and cards built (refresh done and polished: motion, press light, own ⋯ menu and messages; the look is closed for a while, next is phase 7).** The lasso carries a
selection to another page and lets the ink touch the sheet's edge (decisions 2026-12-03): tested; emulator (PC, 2026-12-03): a line
held at the bottom edge took the view to page 2, that sheet outlined, dropped there and still taken. Not on the tablet. Phase 7 waits on his tablet test.

**Phase 7 (Claude writes): built (parts 1-3: Claude's layer and format 5, drawn in purple with
notice and page menu, `ClaudeInbox` fetching `claude-*.json` from the notebook's Drive folder with
the read permission). Unverified: Google granting `drive.readonly` to the unverified app (he taps
"Permitir" in the cloud card), and a real delivery reaching the tablet; battery with the 30 s look.
Rules for Claude: `docs/claude-escribe.md` (copy in the Drive as `Cuaderno/LEEME-claude.md`). Plan: decisions 2026-12-02.**

**Phase 1 (write a page) built, waiting for his class-long trial. Phase 2 (notebooks) in
built: library, pages panel, pulling for a new page, trash; waiting for his week of classes
with it. Phase 3 (lasso) approved and being built in slices: take, move, delete (v26), size, colour, copy, cut, paste (v27), pictures (v28): phase 3 built. Phase 4: PDF import (v30), export keeping the PDF (v31). Pictures pasted from the clipboard and picked from the gallery (v32). Favourite pages, format 4 (v38). The UX round and the PDF's own index (v41): phase 4 built, its test is a whole cátedra guide on the tablet.**

The app opens on the last notebook; the bar's top button goes to the library (subjects down
the left, notebooks as covers, new notebook with its subject and paper). Sheets are A4, light
(dark from the menu). Tools down the left edge: library, pages, pen
(tap it again for the three widths), highlighter, eraser, five colours, undo, redo, menu (export to PDF,
paper light or dark, record pen strokes). The pen writes a fixed-width line; fingers move and zoom. Everything
is saved 1.5 s after a change and when leaving the screen, in `files/notebooks/<subject>/
<id>.cuaderno` (format 1, atomic; layout in `docs/format.md`), with the last file that opened
well kept as `.bak`.

Code: `core` (`Document`: pages, undo, eraser; `Library`: subjects and notebooks on disk), `app/page` (`PageView`: input, zoom, the two
display paths; `Tiles`: the notebook kept drawn in pictures; `Render`: pages and strokes in
points, shared by screen and PDF), `Store`,
`PdfExport`, `WriteActivity`, `LibraryActivity`, `PagesPanel`.

## Verified, and not

- Selection actions only on hold, finger tap away lets go (decisions 2026-12-05): tested
  (`LassoViewTest`: not shown after a loop, a pasted or an inserted picture; the pen held 0.5 s
  shows them and nothing moves; a drag hides them; a finger held shows them; a finger tap on it
  keeps it, away from it lets go with the lasso still in hand). Not on the emulator nor the tablet.

- The page being viewed in the Drive (phase 6 slice 1): tested (core `ShowRuleTest`: 20 s
  after writing, 5 s after turning, leafing uploads nothing, back to the page Claude has
  uploads nothing, leaving sends at once, a failure never retries alone, a page added counts;
  `DriveNowTest` against a stand-in Drive on this machine: folder and file made once then one
  request replacing the content, found by name when the ids are lost, made again when deleted,
  the token in every request; `CloudNowTest`: nothing when not connected, a 1000 px picture
  after 20 s and nothing more, offline waits for leaving, a permission taken back turns it off,
  the switch; the cloud in the top bar opens the card), three seen failing with the code broken
  on purpose. Emulator: the cloud, the card, "Conectar con Google" opens Google's own screens
  (no account there), backing out says it failed, writing unchanged. **Tried for real
  2026-12-02**: on his tablet with the brain's account, the page went to the real Drive
  (`Cuaderno/ahora.png`, a folder of its own made by the app) and Claude read it through the
  claude.ai Drive connector: the header and the handwriting legible. Battery: to measure
  against the baseline below.
- The PDF's index (phase 4 slice 4): tested (`PdfIndexTest` with real PDFs made by PdfBox:
  bookmarks with depth and page, following a page moved and leaving out a trashed one, no PDF
  or an unreadable one gives none, the tab lists them and a tap goes there, no bookmarks says
  so, no tab without a PDF), seen failing with the depth dropped. Render looked at. The line
  where the reader is is marked and follows the page (`PdfIndexTest`, seen failing with the old
  mark, which only lit lines opening exactly the page shown and never moved). Emulator
  (2026-12-01, PC): a 7-page guide with two levels of bookmarks made with Ghostscript, imported
  from the picker; the tab lists them indented with their pages, a tap on "Ejercicio 3" went to
  page 6 and marked it, scrolling back with a finger moved the mark to "Ejercicio 2". The
  emulator showed the index tab squeezed to a sliver (three pills wider than the panel):
  pills narrowed, seen whole after. Not on the tablet nor with a real cátedra PDF.
- UX round on the emulator (2026-12-01, PC): the top bar ("‹ Cuaderno", "pág. 1 / 3", the
  icons) and its tap to the library; rectangle drawn rightwards took two strokes with a blue
  halo; dragged, the box and the ink moved together (screenshot mid-drag); leftwards it took a
  line it only touched, green halo. The finger tap on a picture was not tried there.

- Top bar and icons instead of ⋯ (UX round, steps 5 and 6): tested (`LibraryActivityTest`: the
  bar reads "‹ Circuitos · Teoría · Unidad 3", a tap goes to the library on Circuitos); the
  buttons call what the menu did, no test of their own. Renders 1 and 8 looked at; the
  `tools/screens.sh` renders that had stopped working (the pages panel's list moved down one
  when the ★ tab came) work again. Not on the emulator nor the tablet.
- Finger tap takes a picture (UX round, step 4): tested (`LassoViewTest`: a 0.5 s rest takes
  nothing, a quick tap takes it with the actions shown, the finger moves it, the pen elsewhere
  writes and puts the lasso away, a tap on nothing lets go), seen failing with the tap time
  made long. Not on the emulator (no KVM here) nor the tablet: a real palm is the open question.
- Rectangle select (UX round, step 3): tested (core `LassoTest`: touching takes a line crossing
  with no sample inside, one reached by its half width, a dot, overlapping pictures; a
  rectangle is a loop for the inside rule; app `LassoViewTest`: right takes only what is
  inside, left what it touches, nothing lets go, the green halo), the direction rule seen
  failing reversed. Renders looked at. Not on the emulator (no KVM here) nor the tablet.
- Halo on taken strokes (UX round, step 2): tested (`LassoViewTest`: the taken line ringed,
  the other not, the ink on top, ringed while dragged, gone when let go), seen failing with
  the halo made invisible. Render looked at (light and dark). Not on the emulator (no KVM here)
  nor the tablet.
- Box and ink dragged together (UX round, step 6 of 6): tested; **emulator 2026-12-02 (PC)**:
  box, halo and ink move as one mid-drag (stylus and finger), the box back with its actions
  when let go. "Medir fluidez" while dragging showed half the page's frames (25 against 50 by
  the same count): the box's overlay was redrawn on every move with nothing to draw. Fixed
  (`LassoViewTest.whileDraggedTheOverlayIsNotRedrawnOnEveryMove`, seen failing without it):
  38 against 50. The rest of the gap is not found; not measured on the tablet yet.
- Finger tap on a picture, emulator 2026-12-02 (PC): a picture from the gallery came in taken;
  a quick finger tap took it, the finger moved it (the ink stayed), the pen elsewhere wrote
  and put the lasso away.

- Favourite pages, format 4 (v38, phase 4 slice 3): tested (core: format 4 round trip and
  back to 3 without a star, one undo, copies keep it, a starred blank last page kept on
  opening and counted by the library while an unstarred one is still left out; app
  `PagesPanelTest`: star from the menu, the ★ tab shows only it and a tap goes there, saved,
  undone; the empty tab's hint), three checks seen failing with the code broken on purpose.
  Emulator: three pages, the third starred, the ★ tab, tapped to it, forced stop and reopened
  with the star (the file read on the PC: format 4, `[false, false, true]`); this is where the
  vanishing blank starred page showed up, fixed and retried. Not on the tablet.

- Updater with progress (kit `Updater`): tested (`UpdaterDownloadTest` against a local
  server: whole file with percents up to 100, GitHub's redirect, a cut download leaves no
  file, an error status fails; the cut check seen failing with the length check removed).
  Emulator with the network slowed by `tc`: "Bajando… 9 %", "22 %"; a second tap ignored;
  left the app mid-download, came back to "Instalar · v36", tapped, installed v36; with the
  network stalled mid-download it failed after 21 s with the message and the button back.
  Not on the tablet: the cause of his hang there is a guess (see decisions, 2026-11-23).
- Hold a finger to paste (v36): tested (`LassoViewTest`: "Pegar" after 0.5 s and not before,
  above the finger, the page not moved, pasted centred on the point; a moving finger, nothing
  copied, the pen: no "Pegar"; `PastedTest`: the newer copy wins, the clipboard's time read),
  seen failing with the paste in the middle and with moving never cancelling. Emulator: an
  image copied in Chrome, a finger held, "Pegar" above it, pasted there. Not on the tablet.

- A selection dragged to an edge moves the page (v35): tested (`LassoViewTest`: nothing in the
  first 0.4 s, then the page moves and the stroke ends further down than the pen alone took
  it, stopping at the sheet's end; leaving the edge stops it and coming back waits again), seen
  failing with the page never moving and with the wait never restarting. Emulator: a stroke
  dragged with adb's stylus to the bottom and held, the page went down with it. Not on the tablet.

- A new page needs the pull held (v34): tested (`PageViewTest`: a little, far and let go at
  once, held too short add nothing; held adds one and shows its top), seen failing with the old
  rule. The coast test needed the clock moved past earlier tests (Robolectric turns it back,
  Android's pooled velocity tracker does not). Emulator: the ring filling and the solid "Soltá".
  Not on the tablet.

- Zooming out to a whole page (v33): tested (`PageViewTest`: left smaller it stays, centred;
  pinched past a whole page it springs back to it; zooming in again), seen failing with the old
  limit. Emulator: a raw two-finger pinch (sendevent, root) left the sheet small and centred.
  Not on the tablet.

- Pictures from the clipboard and the gallery (v32): tested (`PastedTest`: an image another app
  copied as a link comes in at its size as JPEG, a big one no longer than 1600 px, text and a
  link to a PDF give nothing, nothing copied offers nothing), two checks seen failing with the
  code broken on purpose. Emulator: an image copied in Chrome, "Pegar imagen" in the menu put
  it on the page under the ink, taken with the lasso; "Insertar imagen" opened the photo picker
  and a gallery photo came in. Not on the tablet: Samsung's own Gallery and screenshot "Copiar"
  are untried.

- Export keeping the PDF (v31, phase 4 slice 2): tested with PdfBox building real PDFs and
  drawing the result (text extracted from the export, ink at the written spot and nowhere
  else although the PDF leaves its drawing state changed, a page turned 90 degrees, the
  notebook's own grid page with ink and highlighter, a blank page left out, a PDF locked
  against changes), three checks seen failing with the code broken on purpose (a fourth showed
  a line that did nothing: removed). Emulator: exported from the menu, the file checked on
  the PC (2 pages, the text extracts, the ink in place, 2.9 KB). Not on the tablet.
- Import a PDF and write on it, format 3 (v30, phase 4 slice 1): tested (core: format 3 round
  trip with one file for the whole PDF and one shared array, the oldest format that holds a
  notebook, a PDF page is never blank, a page added after one is blank and of its size, bad
  files refused, the v3 fixture opens, import into a subject; app with a stand-in reader: drawn
  instead of the paper and under the ink, inverted on dark paper keeping hue, a zoomed part
  sharp and only that part, opened once, unreadable or missing page shows paper and ink, the
  library imports into the subject shown and says "PDF", export takes PDF pages), four checks
  seen failing with the code broken on purpose. Emulator, with a real PDF and Android's
  reader: picker, imported and opened, text sharp, written on, the second (Letter) page,
  forced stop and reopened with the ink, dark paper, the library's cover. Not on the tablet;
  not tried with a real cátedra PDF (size, speed of a long one).
- Pictures, format 2 (v28, phase 3 slice 3): tested (core: format 2 round trip with one file
  for a picture used twice, format 1 when there is none, a missing picture file refused, the v2
  fixture opens, duplicate/paper/trash keep pictures, the lasso takes, moves, scales and removes
  them, clip; app: tiles follow placing, moving, scaling, undo and removing, an inserted picture
  lands in view taken and drawn, moves, shrinks by a corner, deletes, is copied with ink),
  three checks seen failing with the code broken on purpose (one did not at first: the pixel
  check took light paper for the picture's red; fixed). Emulator: Android's picker, a sideways
  EXIF photo came in upright, under the ink, shrunk by a corner, forced stop, reopened with it
  there, the file format 2 with the picture inside. Not on the tablet; not checked in an exported PDF.
- Lasso size, colour, copy, cut, paste (v27, phase 3 slice 2): tested (core `LassoEditTest`:
  scale around a corner with the width, recolour, clip and paste, one undo each; app
  `LassoViewTest`: a corner doubles it around the opposite one, never off the sheet or to
  nothing, recolour, copy then paste on another page taken, cut then paste, "Pegar" only with
  the lasso), three checks seen failing with the code broken on purpose. Emulator: corner
  resize, red, the bar ringing it, copy, scroll, paste in view. Not on the tablet.
- Lasso, take, move, delete (v26, phase 3 slice 1): tested (core `LassoTest`: mostly inside,
  grazing, closing, dots, bounds, move keeps order and samples, one undo each; app `LassoViewTest`:
  loop takes, pen drag, seen while dragged, finger drag vs. finger scroll, palm put back,
  "Borrar" tapped through the page, kept on the sheet, other tool or undo lets go), four checks
  seen failing with the code broken on purpose. Emulator: loop, pen drag, finger drag, "Borrar",
  undo, writing after, dark and light paper. Not on the tablet; the finger drag tried with
  adb's finger, not a real palm.
- Trash (v24): tested (core `TrashTest`: notebook and page there and back, subject gone,
  notebook gone, 30 days, a broken note kept; app: from the form and the panel, restore, asking
  before deleting for good, opening with the last notebook gone), three checks seen failing with
  the code broken on purpose. Emulator: a page and a notebook to the trash, both back where
  they were. Render 10. Not on the tablet.
- Pull past the last page for a new one (v23) and the paper redrawn at once (v22): tested
  (`PageViewTest.pullingPastTheLastPageAddsOne`, `DocumentTest`, `TilesTest`), each seen
  failing with the code broken on purpose, and on the emulator. Not on the tablet; a pinch at the
  end not pulling is read in the code, not tested.
- Pages panel (v21): tested (core: insert, duplicate, move, paper, each one undo; app
  `PagesPanelTest`: open, list without the blank end, tap goes to the page, the hold menu, drag
  to move, all saved), three checks seen failing with the code broken on purpose. Emulator:
  open, go to a page, hold, change the paper, new page, drag both ways, write with it open
  (thumbnail follows). Renders 8 and 9. Not tried on the tablet; dragging tried with adb's
  finger, not a real one.
- Notebooks and the library (v20): tested (core `LibraryTest`, app `LibraryActivityTest`: his
  notebook keeps opening, the bar goes to the library, a cover opens its notebook, a new one
  lands in the subject shown with the paper chosen, rename and move keep the ink, subjects,
  back), two checks seen failing with the code broken on purpose. Emulator: the whole way
  (his notebook opened, library, subject typed, ruled notebook created, written, back), with
  three fixes from it (keyboard, framed covers, light paper samples). Renders 6 and 7. Not tried
  on the tablet.
- Tiles (v18): the page moves at 59-61 frames a second with 1500 strokes a sheet and 54-60
  with 5000 on the emulator, against 23 and 10-12 before (`DenseNotebook`, "Medir fluidez").
  Tested: pieced together it matches drawing at once, and keeps matching after a pen stroke
  (painted on, nothing redrawn), highlighter, eraser, undo, redo, dark paper and a new zoom;
  each of those checks was seen failing with the code broken on purpose. On the emulator: a
  stroke across a seam, undo, dark paper. Not tried: pinch zoom on the tablet (adb cannot
  pinch), and the real fluency there (he reads "Medir fluidez" on a full page).
- Highlighter (v16): tested (seen through while writing and once lifted, the same within
  rounding; under the ink after) and tried on the emulator (front buffer see-through and
  even while the pen is down, ink sharp on top after). Renders: `tools/screens.sh`, 4 and 5.
  Not tried with the real S-Pen.
- Holding the pen still at the end of a stroke straightens a line or rounds a circle (v14):
  tested (core 16, app 21, kit 2 in all) and tried on the emulator with adb's stylus (line, line aimed
  after the hold, circle shown clean while the pen is down, undo). Not tried with the real
  S-Pen: whether 0.6 s and 4 dp feel right is his call.
- Earlier tests (page in points at any zoom, fixed width, fingers never
  write, pen button and eraser end, next page, saved and reloaded, unreadable file set
  aside, recordings replay, cost per pen sample). `tools/screens.sh` draws the screen.
- On an Android 34 emulator at the tablet's size, with adb's simulated stylus and finger:
  writing, undo, redo, eraser, finger scroll (exact to the pixel), reopening after a forced
  stop with the strokes still there, and the exported PDF (one A4 page, opened and looked at).
- The light paper change (colours only) was checked by tests and renders, not on the emulator.
- **Not confirmed on the tablet yet**: the real S-Pen (button, palm while writing), pinch zoom (adb
  cannot pinch), how it feels, battery.

## Next

- **The connector works end to end (2026-12-04, v80):** his tablet linked through Claude's
  link; Claude saw his open page through the connector from the Claude app (his report, "lo
  ve") and from a Claude Code cloud session (`ver_pagina`, `zona: ultimo`: "Sistemas de
  Comunicaciones · Fase 3 · pág. 1 de 1 · vie 4/12 18:05", a statement picture, ~1000x680 px,
  ~900 tokens; a page with no strokes comes whole). `escribir` too: on his tablet Claude looked
  and marked "sin problemas" (his report, 2026-12-04). His claude.ai preferences now send «mirá
  mi nota» to the connector, the Drive as the fallback. Not yet seen: the purple glow, `zona:
  ultimo` on handwriting, a delivery queued while the app is closed, battery after a class: all
  seen in normal use, nothing to set up (he closed the topic, 2026-12-04). His PC's `mirar-nota`
  and the study repo's `/clase` use the connector first (his PC session, 2026-12-04).
  `ahora.png` stays: the fallback when the tablet is not linked, idle while it is.
- **The connector (decisions 2026-12-04, `docs/conector.md`): published 2026-12-04.** Server on
  Cloudflare Workers ("Connector" workflow); all five repository secrets set (`CUADERNO_KEYSTORE`,
  `CUADERNO_SIGNING_PROPERTIES`, `CLOUDFLARE_API_TOKEN`, `CLOUDFLARE_ACCOUNT_ID`, `CONECTOR_KEY`);
  key and address only in his claude.ai connector (the repo is public). Checks: `npm test`,
  `npm run e2e`, `LiveTest`, `ClaudeLiveTest`, `LiveScreenTest`, `tools/live-check.sh` (~180 ms a
  page, 25 KB). Polished after his test (decisions 2026-12-04, last entry): linked, the tablet
  stops uploading `ahora.png` and the card drops "Mostrarle tu página"; the cloud shows the
  connector's state (green, yellow without a line, grey connecting): v84, the first release cut by the
  GitHub "Release" workflow since its secrets were set.
- **Phase 6 slice 2, the backup: built, all 3 PRs merged (v58). Phase 6 is built**; it is
  done when he passes its test on the tablet (criterion in `docs/plan.md`).
  Designs `fase6b-*.png` (`BackupDesignTest`); the real card and restore panel
  `fase6b-real-tarjeta.png`, `fase6b-real-recuperar.png` (`BackupScreenTest`), all by
  `tools/screens.sh`; layout in `docs/format.md` ("The backup").
  Uploading: core `BackupRun` (pending by file size and time, manifest last, a `BackupRecord`
  per notebook written after every upload, deleted notebooks to the Papelera only after every
  other got up, a folder deleted by hand gets everything again; `BackupRunTest`),
  `app/.../cloud/DriveBackup.kt` (`DriveBackupTest` against `FakeDrive`), `CloudBackup` (one
  for the app, background priority, no token asked when nothing changed), the card's block.
  Runs on `WriteActivity.onPause`/`onResume` and `LibraryActivity.onResume`.
  Restoring: core `Restore` (never over a notebook that is there: a copy with its own id and
  "(del Drive)"; an incomplete backup writes nothing; `RestoreTest`), `RestorePanel` from the
  card's "Recuperar desde el Drive" (`CloudBackupTest` backs up, wipes the tablet, restores
  through the panel, byte for byte). Breakages seen failing for each.
  **Verified on his tablet 2026-12-02 (v60):** the first backup against the real Drive
  (Sistemas de Comunicaciones › Fase 1 complete in order, manifest last; a near-blank page
  cropped, "pág. 5 · abajo, en blanco", read fine through the connector), and an exercise
  across two pages read by the Claude app (his report). **Not verified: restoring** ("Recuperar"
  one as a copy): his to try when he wants; phase 6 counts as done for him.
  Left out of the design: the date and page count under each title in the restore list (it
  would download every manifest); the library menu has no restore entry (the card has it).
- **Phase 6 slice 1 built, v44 out. Google Cloud set up 2026-12-02** (steps 1 to 5 below, done
  by Claude in Chrome on the brain's account): project `cuaderno-516522`, Drive API on, consent
  screen, Android client with the package and SHA-1 below. **Published (In production) the same
  day** with the home page and privacy policy on GitHub Pages
  (https://juanmaacontreras.github.io/cuaderno/, `site/`); no verification asked (`drive.file`
  is not sensitive). Brand verification not started: the consent screen keeps saying "app no
  verificada", which only matters when connecting. Step 6 done the same
  day: **slice 1 works end to end** (see "Verified"). The original steps:
  1. https://console.cloud.google.com/projectcreate: project `Cuaderno`.
  2. https://console.cloud.google.com/apis/library/drive.googleapis.com: enable Drive.
  3. https://console.cloud.google.com/auth/overview: consent, External, name `Cuaderno`.
  4. https://console.cloud.google.com/auth/audience: "Publicar app" (in testing it disconnects
     every 7 days).
  5. https://console.cloud.google.com/auth/clients/create: Android, package `com.cuaderno.app`,
     SHA-1 `92:B6:CA:C2:F2:F1:ED:51:74:82:C8:AB:60:03:ED:79:8C:3D:56:61` (the release key's,
     public by nature).
  6. Tablet: the brain's account in Settings → Accounts; update to v44; the cloud → "Conectar
     con Google" → that account → allow; write, wait 20 s, tell Claude.
  A tap on the cloud sends the page at once (hold it for the card) and also backs up the open
  notebook, so its earlier pages are current for an exercise that started on one (v59).
  Pictures for Claude stop below the last thing written, "· abajo, en blanco" in their caption
  (`core` `Reading`; a PDF page is never cut): a half-written page costs half.
  Reading it: the `mirar-nota` skill (dotfiles, every Claude Code project on the PC; tried
  2026-12-02, it read his 21:07 page), the study repo's `/clase` (connector first, resumidor
  #95), and the Claude app through a line in his claude.ai preferences (his to paste). The
  study repo's `/clase` reads it on «mirá mi nota» (resumidor #92, 2026-12-02: the
  PC's `~/gdrive/Cuaderno/ahora.png`, the connector elsewhere). Next: the battery after a
  class; slice 2 (the backup), starting in plan mode with designs.
- **Phase 6 (ecosystem), direction agreed 2026-12-01** (`plan.md`, "Fase 6: dirección
  acordada"): the page being viewed to the Drive for Claude, then the backup. Starts in plan
  mode with rendered designs (the switch, connecting the Google account, an "uploaded" mark).
  Phase 4 waits for his trial with a real cátedra guide; aesthetic changes he has in mind may
  come before.
- **UX round approved 2026-12-01** (decisions): done the box with the ink, the halo, the
  rectangle, the finger tap on pictures, the icons, the top bar: all six done.
  All six tried on the PC's emulator (2026-12-02); the drag made faster. Next: his verdict
  with use, and "Medir fluidez" while dragging on the tablet.

0. **Phase 3 approved (2026-11-19), in three slices.** Done: lasso, move, delete (v26); size,
   colour, copy, cut, paste (v27); pictures (v28, format 2). Phase 3 is built: its test is
   redoing an exercise rearranging parts without rewriting (plan). Shapes (also phase 3 in the
   plan) wait for what feels odd about holding the pen still.
5. Phase 4 (PDF), approved 2026-11-19: import and write on it (v30, format 3); export keeping
   the PDF's text (v31); favourite pages (v38, format 4); the PDF's index. Phase 4 is built: its test is a whole
   cátedra guide solved on the PDF. Phase 5 is set aside (decisions); what follows is his call. Juanma is away: he tries
   v24..v26+ together when back, then the week of classes.
   **Phase 2, in slices** (designs `fase2-*.png` approved). Done: notebooks and the library
   (v20), the pages panel (v21), the paper redrawn at once (v22), pages added by pulling (v23),
   the trash (v24). Its test (plan): a week of classes alongside Samsung Notes.
1. Fluency is fine on the tablet with v11 (90 frames per second, his reading). Battery, first
   reading (2026-12-01, his screenshots of Android's battery screen): Cuaderno 3.2 % since the
   last charge, out of 11 % for the whole tablet; the graph puts the use in about 2 hours, so
   roughly 1.5 % an hour with the screen included (the hours read off the graph by Claude, not
   the app's own foreground time). The baseline for phase 6's uploads. Still open: a class
   day against Samsung Notes.
   He has features in mind beyond Samsung Notes (some from GoodNotes, some new): write
   them in `plan.md` when he lists them, do not build them yet.
2. Holding the pen (v14) "feels odd, it can be improved" (Juanma): ask what exactly (too
   slow, too eager, the line following the pen, how the shape appears) before touching it.
3. Rest of phase 1: light PDF export, only if he prints. Partial eraser dropped (he never
   uses it). Then phase 1 is his call: a whole class written in it without losing anything.
4. Still open: the name, what else he really uses in
   Samsung Notes (`plan.md` section 3 has what he said so far), and a real pen recording
   (menu, "Grabar trazos") for the tests.
