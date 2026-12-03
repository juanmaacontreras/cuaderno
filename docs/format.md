# The notebook file (format 5)

One notebook is one file, `<name>.cuaderno`: a zip. The file is the truth; anything else the
app keeps (library index, thumbnails) is a cache it can rebuild by reading the files.
Code: `core/src/main/kotlin/cuaderno/core/` (`NotebookFile`, `StrokeCodec`). Tests and the
kept fixtures: `core/src/test/` (`FormatTest`, `resources/v1.cuaderno` to `resources/v4.cuaderno`).

```
manifest.json
pages/<page id>.strokes
attachments/<name>          (pictures' image files since format 2, imported PDFs since 3; stored, not compressed)
```

## manifest.json

```json
{
  "format": 1,
  "app": "cuaderno",
  "id": "nb-1",
  "title": "Teoría de Circuitos II",
  "created": "2026-11-16T18:00:00-03:00",
  "modified": "2026-11-16T19:30:00-03:00",
  "pages": [
    {"id": "p1", "width": 595.0, "height": 842.0, "paper": "grid", "strokes": "pages/p1.strokes"}
  ]
}
```

- `format`: a whole number. A reader refuses a file with a higher number than it knows,
  instead of opening it and dropping what it does not understand on the next save.
- `pages`: in reading order. `id` is `[A-Za-z0-9_-]{1,64}`, unique in the notebook.
- `width`, `height`: page points, 1/72 inch (A4 is 595 x 842). Every position in the file is
  in page points, never screen pixels, so a page looks the same on any device.
- `paper`: `blank`, `ruled`, `grid` or `dotted`.
- `pictures` (format 2, only on a page that has any): see below.
- `pdf` (format 3, only on a page of an imported PDF): see below.
- `favourite` (format 4, only on a page marked with a star): `true`. A missing key is `false`.
  The file is format 4 only while some page has a star; without one it is written as before.
- `claude`, `claudeHidden` (format 5, a page) and `delivered` (format 5, the notebook): see
  "Claude's layer" below.
- A reader ignores manifest keys it does not know.

## Pictures (format 2)

```json
"pictures": [{"file": "attachments/pic-3290d660f1699474fef8.jpg", "x": 121.9, "y": 74.8, "width": 196.4, "height": 130.9}]
```

- In drawing order, all of them on the paper and under every stroke.
- `x`, `y`, `width`, `height`: page points, the picture's box; the image is stretched to it
  (the app keeps its proportions when placing and resizing).
- `file`: an entry in the zip, `attachments/` plus a name matching `[A-Za-z0-9_.-]{1,128}`. The
  app names a picture by its content (`pic-` and 20 hex digits of its SHA-256), so one image
  shown twice, on one page or several, is one file. Missing or a bad name: `FormatException`.
- The app writes JPEG, upright, at most 1600 pixels on its long side (`app/.../Pictures.kt`).
  A reader takes any image Android can decode; one it cannot shows as an empty frame.
- In memory each `Picture` carries its bytes, so a page copied anywhere (duplicated, to the
  trash and back, pasted into another notebook) takes its pictures with it.
- **A notebook without pictures is still written as format 1**, so an app from before pictures
  keeps opening it; only a notebook with at least one picture is written as 2 (3 with a PDF).

## A PDF to write on (format 3)

```json
"pdf": {"file": "attachments/pdf-9c1f0e2a7b3d4c5e6f70.pdf", "page": 0}
```

- The page is that page of the PDF (`page` counts from 0), drawn on the sheet instead of the
  paper and under pictures and ink. The page's `width` and `height` are the PDF page's, in points.
- `file`: like a picture's, named by its content (`pdf-` and 20 hex digits of its SHA-256): the
  whole PDF is one file however many pages use it. Missing, a bad name or a negative `page`:
  `FormatException`. A `page` past the PDF's end, or a PDF the reader cannot open, shows plain
  paper; the file and the ink stay as they are.
- Importing makes one page per PDF page; a page added after one is a plain blank page of its
  size. Each `Page` in memory carries the PDF's bytes (one shared array), so duplicating, the
  trash and back keep it. A page sent to the trash takes the whole PDF with it.
- Attachments (pictures and PDFs) are written stored, without compression: they are
  compressed already, and a big PDF is copied on every save.

**A notebook is written in the oldest format that holds it:** 1 with nothing more than ink,
2 with pictures, 3 with a PDF, 4 with a star, 5 with anything of Claude's.

## Claude's layer (format 5)

What Claude wrote on a page (phase 7), on a layer of its own over the ink: the pen, the eraser
and the lasso never touch it; the page menu hides it or deletes it.

```json
"claude": [
  {"kind": "check", "x": 249.9, "y": 177.9},
  {"kind": "ring", "x": 226.1, "y": 252.3, "width": 65.5, "height": 23.8},
  {"kind": "note", "x": 386.8, "y": 246.4, "text": "revisá este término", "toX": 291.6, "toY": 264.2}
],
"claudeHidden": true
```

- Page points like everything else. `check` and `cross` are centred on `x`, `y`, `width` across
  (14 when missing); `ring` (an ellipse) and `box` go round `x`, `y`, `width`, `height`; `note` is
  `text` (at most 140 characters) from `x`, `y` (its baseline), with an arrow to `toX`, `toY`
  when both are there. An unknown `kind`, or a note without text: `FormatException`.
- `claudeHidden`: the layer is there but not shown. Missing: `false`.
- `delivered`, on the notebook: the ids of Claude's deliveries already taken in, so none comes in
  twice, even after "Deshacer" or deleting its marks.
- Code: `cuaderno.core.Mark`, `Delivery`, `Document.receive`.

## Claude's deliveries (phase 7)

Claude does not edit notebook files: it leaves a delivery, a small JSON file, right in the
notebook's folder in the Drive, `Cuaderno/<subject>/<title>/claude-<when>.json` (with the
statement's PNG beside it, also named `claude-…`), and the app takes it in once. The Claude
connector can add files to the app's folders but not change the app's files, and the app sees
the connector's files only with the read permission (`drive.readonly`, asked apart:
`GoogleAccess.forClaude`, `ClaudeInbox`). The backup ignores these files; Claude may trash its
own old ones.

```json
{"cuaderno": 1, "page": 7,
 "marks": [{"kind": "check", "x": 420, "y": 355}, {"kind": "note", "x": 650, "y": 470, "text": "revisá este término", "toX": 490, "toY": 500}],
 "statement": {"image": "enunciado-p2.png", "after": 7, "title": "Recuperatorio · Problema 2"}}
```

- `cuaderno`: the delivery's version, 1; a higher one is refused. `id`: the file's name without
  `.json` unless given (`[A-Za-z0-9_.-]{1,96}`).
- Positions are **pixels of the picture Claude saw** (`ahora.png`, `paginas/NNN.png`): 1000 wide,
  the page starting 56 down, under the caption (`image: {"width", "top"}` if another). The app
  turns them into points: `x · page width / 1000`, `(y − 56) · page width / 1000`.
- `page`: from 1, as the caption counts. Marks for a page that is not there are left out.
- `statement`: `image`, a PNG in the same folder, named `claude-….png`; it becomes a new page after page `after` (0:
  first; missing: after `page`, or at the end), with the paper and size of the page before it,
  the picture one grid square (14.17 pt) from the top and sides, its full width.
- A delivery that cannot be used still counts as taken in, so it is not tried again.

## pages/<id>.strokes

Binary, little-endian.

| Bytes | What |
|---|---|
| 4 | `CDNS` |
| 2 | version, unsigned: 1 |
| 4 | number of strokes |

Then each stroke, in drawing order (later ones on top):

| Bytes | What |
|---|---|
| 1 | tool: 0 pen, 1 highlighter |
| 4 | colour, ARGB |
| 4 | width in page points, float |
| 1 | channels: which values each sample carries after x and y. Bit 0 pressure (0..1), bit 1 time (ms since the stroke began), bit 2 tilt (radians), bit 3 orientation (radians). Bits 4 to 7 must be 0 |
| 4 | number of samples, at least 1 |
| n x 4 x (2 + channels set) | per sample: x, y, then the channels present in bit order, all floats |

A channel whose value is 0 in every sample is left out and reads back as 0. Everything the
pen reported is kept even when the brush that drew it ignored it: a later brush can use it.

A truncated entry, bytes after the last stroke, an unknown tool or channel bit: the reader
fails with `FormatException`. It never returns half a page.

## Saving

`NotebookFile.write` writes the whole zip to `<name>.cuaderno.tmp`, forces it to disk and
renames it over the notebook in one step. A crash or a full disk at any point leaves the
previous file whole (`FormatTest.aSaveThatFailsLeavesThePreviousFileWhole`).

## Where notebooks live

`files/notebooks/` in the app's private storage. A subject is a folder there and a notebook is
a file in it, `<subject>/<id>.cuaderno`; a notebook right in `notebooks/` has no subject (the
first one, `cuaderno.cuaderno`, from before subjects). Moving a notebook to another subject
moves its file; the notebook file itself does not say its subject, so format 1 is unchanged.
Code: `cuaderno.core.Library`.

`notebooks/library.json` adds only what the folders cannot say, and is written atomically:

```json
{"subjects": [{"name": "Circuitos", "color": -7815984}], "last": "Circuitos/nb-1731880000000.cuaderno"}
```

- `subjects`: their order and colour (ARGB). A folder missing here is still a subject, after
  these, with a colour picked by the app.
- `last`: the notebook opened last, relative to `notebooks/`.

Lost or unreadable, it is ignored and rebuilt: only colours, order and `last` go
(`LibraryTest.losingTheIndexLosesNoNotebook`).

## The trash

`files/trash/`, beside `notebooks/` (never inside it, so it is never taken for a subject).
Each deleted thing is two files with the same stem (`t<date digits>-<n>`):

- `<stem>.cuaderno`: a notebook file (format 1, 2 or 3, like any). A deleted notebook is its own file, moved here; a deleted page is
  kept as a notebook of that one page.
- `<stem>.json`, written atomically before the notebook file moves:

```json
{"kind": "page", "title": "Teoría", "from": "Circuitos/nb-1.cuaderno", "page": 1, "deleted": "2026-11-18T10:00:00-03:00"}
```

`from` is where it was, relative to `notebooks/` (for a page, its notebook); `page` (pages only)
its place, 0 first. Restoring puts a notebook back in its subject (none if that is gone) and a
page back at its place in its notebook (a notebook of its own if that is gone too). After 30 days
both files are deleted when the library opens. A note without its file, or unreadable, is
skipped and its file kept. Code: `cuaderno.core.Trash`.

## The backup in the Drive (phase 6, slice 2)

The same parts as the file, one by one, so only what changed goes up. In the Drive of the
account connected in the app, with the `drive.file` permission (the app sees only what it made):

```
Cuaderno/                       the app's folder, at the top of "Mi unidad"
  ahora.png                     the page being viewed (slice 1)
  <subject>/<notebook title>/   one folder per notebook; a notebook without subject: Cuaderno/<title>/
    manifest.json               the file's manifest.json
    pages/<id>.strokes          the file's entries, same names, same bytes
    attachments/<name>
    paginas/001.png ...         a picture of each page, to read (not needed to restore)
  Papelera/<notebook title>/    a notebook deleted in the app; never deleted by the app
```

- The parts are exactly the file's entries (`NotebookFile.parts`); a notebook is put back
  together from them with `NotebookFile.fromParts` and written with `writeParts`, atomically.
  `BackupTest` takes every kept fixture apart and back, byte for byte.
- **Order:** parts and pictures first, `manifest.json` after them, deletions last
  (`cuaderno.core.BackupPlan`). A cut at any point leaves a manifest whose parts are all there.
- **Only what changed:** the app keeps each uploaded name's SHA-256 per notebook and uploads a
  name only when it differs. Attachments are named by their content, so one already up never
  goes again. A page's picture changes with its ink, anything else about it, or its place.
- The folder carries the notebook's id (Drive `appProperties`, key `cuaderno`), so a rename
  or another subject moves the folder instead of uploading it again; a notebook back from the
  app's trash finds its folder in `Papelera/` and moves it back.
- A part the notebook no longer uses (a deleted page, its picture) goes to the Drive's own
  trash, after the manifest; Drive empties it after 30 days.
- **In the tablet,** `files/backup/<sha-256 of the id, 24 hex>.json`, one per notebook, written
  atomically after every upload: the file it came from (`path`, `stamp` = path, size and time),
  the folder's id, its subject and title, and each uploaded name's fingerprint and Drive id.
  A notebook is read only when its stamp changed. Lost, it costs one upload of everything
  (an existing file of the same name is replaced, never doubled). Code: `cuaderno.core.BackupRun`.
- The pictures are 1000 px wide, headed `pág. N`, on light paper (`NowImage`).
- **Restoring** (`cuaderno.core.Restore`) reads every part but the pictures, puts them together
  with `fromParts` (a missing one refuses the whole: nothing is written) and writes the file
  atomically in its subject. A notebook whose id is already in the tablet comes in as a copy
  with a new id and " (del Drive)" after its title.

## Changing the format

1. Raise `FORMAT` (or the strokes `VERSION`) and keep reading every older one.
2. Save a fixture of the version being left (`CUADERNO_FIXTURE=<path>` writes v2,
   `CUADERNO_FIXTURE_V3=<path>` v3, while `gradle :core:test` runs) into `core/src/test/resources/` and add a test that opens it.
3. Update this file in the same PR.

## Not in the format yet

Saved versions (phase 1), the PDF's own index (4, read from the PDF itself, so it may need no key), text boxes (5). Each is expected to add
manifest keys or entries, with a format bump when an older reader would lose it.
