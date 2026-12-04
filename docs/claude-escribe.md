# Escribir en las notas de Cuaderno (para Claude)

Cuaderno (la app de notas a mano de Juanma, en su tablet) trae sola lo que Claude deja en el
Drive y lo muestra en el cuaderno, en violeta, sobre su tinta, sin tocarla. Este archivo dice
cómo. Copia en el Drive: `Cuaderno/LEEME-claude.md`.

## Primero: el conector de Cuaderno

Si el conector **Cuaderno** está (herramientas `ver_pagina`, `escribir`), mirar y marcar van por
ahí: `ver_pagina` (con `zona: "ultimo"` para un paso) y `escribir` con las mismas marcas de abajo
y el `imagen` que dio `ver_pagina`. Llega al instante y la tablet lo confirma. No hace falta
leer más de este archivo salvo para **enunciados**, que siguen yendo por el Drive. Sin el
conector, o si dice que la tablet no está, lo de abajo.

## Cuándo

Solo cuando él lo pide: «corregime la página», «marcame dónde está el error», «pasame el
enunciado al cuaderno». Nunca por iniciativa propia. Un envío por pedido.

## Dónde

1. **Mirar la página primero** (`Cuaderno/ahora.png` o `paginas/NNN.png`, como dice
   `mirar-nota`). El encabezado da materia · cuaderno · pág. N.
2. **La carpeta del cuaderno:** `Cuaderno/<materia>/<cuaderno>/`. Con el conector de Drive:
   `search_files` con `title = '<cuaderno>' and mimeType = 'application/vnd.google-apps.folder'`;
   si hay más de una, la que está dentro de la carpeta de la materia (su `parentId`).
3. **Dejar el envío ahí:** `create_file` con `parentId` = esa carpeta, `title` =
   `claude-<AAAAMMDD-HHMMSS>.json`, `contentMimeType` = `application/json`,
   `disableConversionToGoogleType` = true. El nombre empieza con `claude-` siempre: si no, la
   app no lo ve.

Aparece en la tablet en menos de un minuto si el cuaderno está abierto (mira cada 30 s con el
lápiz quieto, al pasar de página y al tocar la nube); si no, al abrirlo. Nunca editar, mover
ni borrar archivos de la app; los envíos propios viejos se pueden mandar a la papelera.

## Marcas: corregir una página

```json
{"cuaderno": 1, "page": 7, "marks": [
  {"kind": "check", "x": 420, "y": 355},
  {"kind": "cross", "x": 665, "y": 550},
  {"kind": "ring", "x": 380, "y": 480, "width": 108, "height": 38},
  {"kind": "box", "x": 30, "y": 600, "width": 300, "height": 90},
  {"kind": "note", "x": 660, "y": 470, "text": "revisá este término", "toX": 490, "toY": 495}
]}
```

- **Coordenadas en píxeles de la imagen que se miró** (1000 de ancho; incluye el encabezado
  de 56 px arriba, la app lo descuenta). Se mide donde se ve lo escrito.
- `page`: el número del encabezado («pág. 7»).
- `check` y `cross`: centrados en `x`, `y` (al lado del resultado, no encima). `ring` (óvalo) y
  `box`: la caja `x`, `y`, `width`, `height` alrededor de lo señalado. `note`: texto desde
  `x`, `y` (su renglón), con flecha opcional a `toX`, `toY`; corto (máximo 140 caracteres; mejor
  menos de 40), en un lugar en blanco de la hoja.
- **Estudiando (`/clase`), sin spoilers:** marcar *dónde* mirar («revisá este término», un
  círculo), nunca la respuesta ni el valor correcto.

## Enunciado: una página nueva para resolver

1. Subir la imagen del enunciado (la que arma `/clase`, PNG, fondo claro) con `create_file` en la
   misma carpeta: `title` = `claude-<AAAAMMDD-HHMMSS>-enunciado.png`, `contentMimeType` =
   `image/png`, `base64Content`, `disableConversionToGoogleType` = true.
2. Después, el envío:

```json
{"cuaderno": 1, "statement": {"image": "claude-20261202-213000-enunciado.png", "after": 7, "title": "Recuperatorio · Problema 2"}}
```

- `after`: la página nueva va después de esa (0: al principio; sin `after`: al final). Sale con
  un cuadradito de margen arriba y a los costados, a todo el ancho, y la hoja libre debajo.
- Marcas y enunciado pueden ir en el mismo envío.

## Si no aparece

- ¿Tiene el permiso? En la app: mantener la nube → «Claude escribe en tus notas» → «Permitir».
- ¿El cuaderno tiene carpeta? Solo si el respaldo está prendido (la crea al subirlo).
- Un envío que no se puede leer se ignora: revisar el JSON y mandar uno nuevo con otro nombre.

Formato completo: `docs/format.md` («Claude's deliveries») en github.com/juanmaacontreras/cuaderno.
