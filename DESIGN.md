---
name: Conciliación de tarjetas
description: Panel de operación para cerrar cada corte con cifras que cuadran al centavo
colors:
  azul-veris: "#276cf0"
  azul-veris-intenso: "#1f5bd1"
  tinta-marina: "#05243f"
  azul-veris-suave: "#e6eefd"
  azul-veris-tenue: "#f2f8fe"
  azul-llave: "#d6e8f8"
  borde-fila-elegida: "#276cf0"
  borde-zona: "#b3d4f0"
  sobre-marca: "#ffffff"
  texto-secundario: "#5a6576"
  papel-gris: "#f5f6f8"
  superficie: "#ffffff"
  borde: "#e3e6eb"
  borde-control: "#7a8594"
  separador: "#edf0f3"
  cabecera-tabla: "#f8f9fb"
  fila-hover: "#fafbfc"
  esqueleto: "#eef0f3"
  exito: "#166534"
  exito-contenedor: "#dcfce7"
  advertencia: "#92400e"
  advertencia-contenedor: "#fef3c7"
  peligro: "#991b1b"
  peligro-contenedor: "#fee2e2"
  peligro-suave: "#fef2f2"
  informacion: "#1e40af"
  informacion-contenedor: "#dbeafe"
  neutro: "#475569"
  neutro-contenedor: "#eef1f5"
  barra-exito: "#16a34a"
  barra-advertencia: "#b45309"
  barra-peligro: "#dc2626"
  barra-informacion: "#0284c7"
  barra-neutro: "#64748b"
typography:
  titulo:
    fontFamily: "'Inter Variable', system-ui, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif"
    fontSize: "1.75rem"
    fontWeight: 700
    lineHeight: "2.25rem"
    letterSpacing: "-0.01em"
  titulo-dialogo:
    fontFamily: "'Inter Variable', system-ui, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif"
    fontSize: "1.25rem"
    fontWeight: 600
    lineHeight: "1.75rem"
  subtitulo:
    fontFamily: "'Inter Variable', system-ui, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif"
    fontSize: "1rem"
    fontWeight: 600
    lineHeight: "1.5rem"
  cuerpo:
    fontFamily: "'Inter Variable', system-ui, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif"
    fontSize: "0.875rem"
    fontWeight: 400
    lineHeight: "1.25rem"
  ayuda:
    fontFamily: "'Inter Variable', system-ui, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif"
    fontSize: "0.8125rem"
    fontWeight: 400
    lineHeight: "1.125rem"
  leyenda:
    fontFamily: "'Inter Variable', system-ui, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif"
    fontSize: "0.75rem"
    fontWeight: 400
    lineHeight: "1rem"
  seccion:
    fontFamily: "'Inter Variable', system-ui, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif"
    fontSize: "1.125rem"
    fontWeight: 600
    lineHeight: "1.5rem"
  dato:
    fontFamily: "'Inter Variable', system-ui, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif"
    fontSize: "1.25rem"
    fontWeight: 600
    lineHeight: "1.75rem"
    fontFeature: "tnum"
  importe:
    fontFamily: "'Inter Variable', system-ui, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif"
    fontSize: "0.8125rem"
    fontFeature: "tnum"
  codigo:
    fontFamily: "ui-monospace, 'Cascadia Mono', 'SFMono-Regular', Consolas, monospace"
    fontSize: "0.8125rem"
rounded:
  pequeno: "4px"
  control: "8px"
  tarjeta: "12px"
  pildora: "999px"
spacing:
  "1": "4px"
  "2": "8px"
  "3": "12px"
  "4": "16px"
  "5": "20px"
  "6": "24px"
  "8": "32px"
  "10": "40px"
components:
  boton-principal:
    backgroundColor: "{colors.azul-veris}"
    textColor: "{colors.sobre-marca}"
    rounded: "{rounded.control}"
    height: "40px"
    padding: "0 24px"
  boton-secundario:
    backgroundColor: "{colors.superficie}"
    textColor: "{colors.tinta-marina}"
    rounded: "{rounded.control}"
    height: "40px"
    padding: "0 24px"
  boton-de-texto:
    textColor: "{colors.azul-veris-intenso}"
    rounded: "{rounded.control}"
    height: "40px"
    padding: "0 12px"
  boton-peligro:
    backgroundColor: "{colors.peligro}"
    textColor: "{colors.sobre-marca}"
    rounded: "{rounded.control}"
    height: "40px"
    padding: "0 24px"
  campo:
    backgroundColor: "{colors.superficie}"
    textColor: "{colors.tinta-marina}"
    rounded: "{rounded.pequeno}"
    height: "40px"
    typography: "{typography.cuerpo}"
  seccion:
    backgroundColor: "{colors.superficie}"
    rounded: "{rounded.tarjeta}"
    padding: "20px 24px"
  dialogo-pequeno:
    backgroundColor: "{colors.superficie}"
    rounded: "{rounded.tarjeta}"
    width: "32rem"
  dialogo-mediano:
    backgroundColor: "{colors.superficie}"
    rounded: "{rounded.tarjeta}"
    width: "40rem"
  dialogo-amplio:
    backgroundColor: "{colors.superficie}"
    rounded: "{rounded.tarjeta}"
    width: "60rem"
  panel-lateral:
    backgroundColor: "{colors.superficie}"
    width: "420px"
  panel-lateral-amplio:
    backgroundColor: "{colors.superficie}"
    width: "560px"
  hoja-inferior:
    backgroundColor: "{colors.superficie}"
    rounded: "{rounded.tarjeta}"
  fila-comoda:
    height: "40px"
  fila-compacta:
    height: "32px"
  etiqueta-de-estado-exito:
    backgroundColor: "{colors.exito-contenedor}"
    textColor: "{colors.exito}"
    rounded: "{rounded.pildora}"
    height: "24px"
    padding: "0 10px 0 6px"
  etiqueta-de-estado-advertencia:
    backgroundColor: "{colors.advertencia-contenedor}"
    textColor: "{colors.advertencia}"
    rounded: "{rounded.pildora}"
    height: "24px"
    padding: "0 10px 0 6px"
  etiqueta-de-estado-peligro:
    backgroundColor: "{colors.peligro-contenedor}"
    textColor: "{colors.peligro}"
    rounded: "{rounded.pildora}"
    height: "24px"
    padding: "0 10px 0 6px"
  etiqueta-de-estado-informacion:
    backgroundColor: "{colors.informacion-contenedor}"
    textColor: "{colors.informacion}"
    rounded: "{rounded.pildora}"
    height: "24px"
    padding: "0 10px 0 6px"
  etiqueta-de-estado-neutro:
    backgroundColor: "{colors.neutro-contenedor}"
    textColor: "{colors.neutro}"
    rounded: "{rounded.pildora}"
    height: "24px"
    padding: "0 10px 0 6px"
  menu:
    backgroundColor: "{colors.azul-veris}"
    textColor: "{colors.sobre-marca}"
    width: "232px"
  menu-elemento:
    textColor: "{colors.sobre-marca}"
    rounded: "{rounded.control}"
    height: "40px"
    padding: "0 12px"
  menu-elemento-hover:
    backgroundColor: "{colors.azul-veris-intenso}"
    textColor: "{colors.sobre-marca}"
  menu-elemento-activo:
    backgroundColor: "{colors.sobre-marca}"
    textColor: "{colors.tinta-marina}"
  pestana-del-corte:
    textColor: "{colors.tinta-marina}"
    rounded: "{rounded.control}"
    height: "40px"
  pestana-del-corte-elegida:
    backgroundColor: "{colors.azul-veris-suave}"
    textColor: "{colors.tinta-marina}"
  barra-superior:
    backgroundColor: "{colors.superficie}"
    height: "64px"
    padding: "0 32px"
---

# Design System: Conciliación de tarjetas

Especificación de diseño del panel: la referencia obligatoria para implementar. Es el sistema «El tablero de control» (tokens `--conc-*` del UX-02, AP-418). Recoge lo hecho en el UX-07 (rama `feature/VCTDC-PEND-mejora-del-espacio-del-corte`) y, **como objetivo**, el refinamiento aprobado del UX-08 (AP-461 a AP-469, `docs/ux-ui-redesign/08-refinamiento-integral/`). No propone un mundo visual nuevo.

- **Lo que todavía no está en el código** lleva la marca **«UX-08, incremento N»**. La marca se quita cuando ese incremento lo implementa.
- **Si el archivo y el código no coinciden** en algo que no lleva esa marca, manda el código y este archivo se actualiza.
- **Dónde está cada cosa en el código:**
  - los tokens, en `angular-workspace/projects/panel/src/estilos/tokens/`;
  - el tema de Angular Material, en `angular-workspace/projects/panel/src/estilos/_tema.scss`;
  - las medidas compartidas, en `angular-workspace/projects/panel/src/app/shared/medidas/medidas.ts`.
- **La referencia técnica** son Angular Material y CDK 22: `MatDialog`, `MatBottomSheet`, `MatSnackBar`, `MatMenu`, `cdkTrapFocus`, `BreakpointObserver`, `LiveAnnouncer` y `MatTooltip`. La única dependencia añadida es la letra, `@fontsource-variable/inter` (OFL-1.1; Typography).

## Overview

**Creative North Star: "El tablero de control"**

Concepto del refinamiento (UX-08): **«El estado manda, la cifra demuestra»**. Primero se ve cómo está cada cosa y qué falta; la cifra es la prueba, no el titular.

El panel es un tablero de control para cerrar cortes. Cada pantalla dice qué falta, en qué etapa está el corte y qué sigue, y pone por delante los estados, las etapas y los avisos que piden una decisión. El tono es **sobrio y preciso**: plano, denso y calmado. La confianza sale de la exactitud de las cifras, no del adorno.

### Identidad visual

- **Marca provisional** (UXD-14): el logotipo público de VERIS en PNG, sobre una placa blanca, y el **Azul VERIS** (#276cf0) como color de marca y del menú lateral (AP-461, AP-463). Se sustituye cuando VERIS entregue su guía de marca (Q-61). Mientras tanto, el panel no crea una identidad propia.
- **El color tiene dos trabajos y ninguno más:**
  - el Azul VERIS identifica el producto en el menú lateral y marca la acción principal y la etapa en curso;
  - los cinco papeles de estado (éxito, advertencia, peligro, información y neutro) dicen cómo está cada cosa, siempre con icono y texto.

  Todo lo demás son superficies blancas con borde fino sobre Papel gris, con el texto en Tinta marina.
- **Densidad de herramienta de trabajo diario:** controles y filas de 40 px, tablas que se desplazan dentro de su caja y cifras alineadas a la derecha con dígitos tabulares.
- **Ventanas solo cuando la tarea lo pide:** lo que se puede hacer en la página se hace en la página.

**Key Characteristics:**
- Plano por defecto: borde de 1 px para separar y sombra solo para lo que queda encima.
- Un menú lateral en Azul VERIS y el contenido blanco sobre Papel gris.
- Cinco papeles de estado, cada uno con texto oscuro sobre su contenedor claro.
- Inter, servida por el propio panel y sin fuentes de Internet, con una escala corta de pasos.
- Cifras tabulares, alineadas a la derecha, con su veredicto a la vista.
- Un solo acento de advertencia o peligro por pantalla (UX-08, incrementos 4 y 5).
- Ventanas contextuales: tres anchos de diálogo, panel lateral y, en el estrecho, hoja inferior.
- WCAG 2.2 AA: contraste comprobado por token y foco visible de 2 px.

## Colors

Una paleta de oficina: un azul de marca, una tinta marina para el texto, grises fríos para las superficies y cinco papeles de estado con contraste comprobado. Los valores del frontmatter son normativos. Cada color es un token `--conc-*` de `tokens/_color.scss`.

### Primary
- **Azul VERIS** (#276cf0, `--conc-marca`):
  - se usa en el fondo del menú lateral, el botón principal relleno, la etapa en curso, el foco visible y los medidores;
  - sobre blanco da 4,7:1;
  - nunca va como texto sobre Papel gris (4,3:1).
- **Azul VERIS intenso** (#1f5bd1, `--conc-marca-intenso`):
  - enlaces, botones de texto, la etiqueta de un campo con el foco, el detalle de la etapa en curso y el elemento del menú bajo el cursor;
  - supera 4,8:1 sobre todos los fondos del panel (UXQ-01, AP-431).
- **Azul VERIS suave** (#e6eefd): la fila o el elemento elegido, la pestaña del corte elegida y el fondo del avatar.
  - La fila elegida lleva además un **borde de fila elegida**, para que la selección no dependa solo del tono (UXM-02; UX-08, incremento 0).
  - El borde es el Azul VERIS (`--conc-borde-fila-elegida`), de 3 px a la izquierda de la fila: 4,0:1 sobre el azul suave y 4,4:1 sobre el tenue (P2, AP-471).
- **Azul VERIS tenue** (#f2f8fe) y **Borde de zona** (#b3d4f0): la zona para soltar archivos, la opción elegida y el fondo de la etapa en curso.
- **Azul llave** (#d6e8f8): resalta las llaves de cruce.

### Neutral
- **Tinta marina** (#05243f): el texto principal, los avisos breves y el texto del elemento activo del menú. Da 15,8:1 sobre blanco. Es también el tono de la sombra y del velo.
- **Texto secundario** (#5a6576): etiquetas, ayudas, encabezados de tabla y detalles.
- **Tercer paso de texto** (UXM-01): leyendas, unidades y «de N». **No tiene color propio:** es el tamaño Leyenda en texto secundario (P1, AP-471).
  - Un gris que cumpliera 4,5:1 en todos los fondos (#626b7a) apenas se distinguiría del secundario (1,1:1).
- **Papel gris** (#f5f6f8): el fondo de la página, solo detrás del contenido.
- **Superficie** (#ffffff): secciones, tablas, diálogos, paneles, menús y la barra superior.
- **Bordes:** **Borde** (#e3e6eb) para el contorno de las secciones, **Borde de control** (#7a8594) para el de los botones secundarios y los campos, que da 3,7:1 sobre blanco para que el control se distinga (1.4.11), y **Separador** (#edf0f3) para la línea entre filas.
- **Fondos de tabla y de carga:** **Cabecera de tabla** (#f8f9fb) para el encabezado fijo, **Fila bajo el cursor** (#fafbfc) y **Esqueleto** (#eef0f3) para las líneas de carga.

### Estados
- **Pares de estado:** **Éxito** (#166534 sobre #dcfce7), **Advertencia** (#92400e sobre #fef3c7), **Peligro** (#991b1b sobre #fee2e2), **Información** (#1e40af sobre #dbeafe) y **Neutro** (#475569 sobre #eef1f5).
  - Cada texto sobre su contenedor da entre 6,4:1 y 7,2:1.
  - **Peligro suave** (#fef2f2) es un fondo de peligro aún más leve.
- **Barras** (#16a34a, #b45309, #dc2626, #0284c7 y #64748b): la versión saturada de cada estado, para el borde de acento de las alertas, de la etapa del banco y de las tarjetas de grupo que piden acción, y para los medidores. Llegan a 3:1 sobre blanco.
- **Qué significa cada papel:**

| Papel | Significa |
|---|---|
| Éxito | Conciliado, cuadra, contabilizado, al día |
| Advertencia | Pide una decisión: cruce débil, pendiente dentro de plazo, sobrante |
| Peligro | Error abierto, no cuadra, plazo vencido, falló, acción destructiva |
| Información | En proceso, pendiente legítimo, exportado |
| Neutro | Cerrado, anulado, sin datos, sin iniciar |

### Velo
**Velo** (`rgb(5 36 63 / 32%)`): Tinta marina al 32 %, detrás de un diálogo, de un panel que se abre encima o de la hoja inferior.

### Named Rules
**The Solo Tokens Rule.** Ninguna pantalla usa un color suelto.
- Si hace falta uno nuevo, se añade a `tokens/_color.scss` con su contraste comprobado.
- `npm run estilos` (`angular-workspace/herramientas/comprobar-estilos.mjs`) rechaza los colores sueltos, comprueba el contraste de los pares de tokens y comprueba que el tema use los mismos colores.

**The Barra No Es Texto Rule.** Los colores de barra son para bordes, filetes y medidores, nunca para texto. El texto de estado usa el tono oscuro de su papel.

**The Un Acento Por Pantalla Rule** (UX-08; se aplica pantalla a pantalla en los incrementos 4 y 5). En cada vista hay como mucho un bloque con papel de advertencia o peligro a pleno contenedor. Lo demás va en la etiqueta de estado, para que lo que pide atención no compita consigo mismo.

**The Sin Colores De Material Rule** (UX-08, incremento 0). Los componentes no usan `--mat-sys-*` ni el rojo `#d7263d` del tema: el error de campo usa Peligro.

**The Azul Sobre Blanco Rule.** El Azul VERIS solo va como texto o icono sobre blanco. Sobre Papel gris, sobre la fila elegida o sobre una alerta, se usa el Azul VERIS intenso.

## Typography

**Display Font:** Inter, variable (`'Inter Variable'`), servida por el panel desde `@fontsource-variable/inter`, solo con el subconjunto latino. De respaldo, la letra del sistema (`system-ui`, 'Segoe UI', Roboto, 'Helvetica Neue' y Arial).
**Body Font:** la misma.
**Label/Mono Font:** `ui-monospace` (con 'Cascadia Mono', 'SFMono-Regular' y Consolas), **solo para códigos**: lotes, vales, autorizaciones, asientos, documentos y huellas. Los importes van en Inter con dígitos tabulares (D1 = B, AP-464).

**Character:** una sola familia, igual en todos los equipos. El panel la sirve él mismo: sigue sin haber fuentes de Internet (DEC-062). La jerarquía sale del tamaño y del peso, no del cambio de familia. La monoespaciada se reserva para los códigos que la analista compara carácter por carácter.

### Hierarchy
- **Título** (700, 1.75rem/2.25rem, −0.01em): uno solo por pantalla, el `h1`.
  - En las pestañas del corte, un `h1` corto por pestaña, con el liquidador y el periodo en la banda de contexto (UX-08, incremento 4).
- **Título de diálogo** (600, 1.25rem/1.75rem): el título de los diálogos, de los paneles y de la hoja inferior.
- **Sección** (600, 1.125rem/1.5rem; UX-08, incremento 0): el `h2` de cada sección.
- **Subtítulo** (600, 1rem/1.5rem): el veredicto «cuadra» o «no cuadra» y los títulos menores. Hasta el incremento 0, es también el `h2`.
- **Dato** (600, 1.25rem, dígitos tabulares; UX-08): las cifras de la ecuación de control y los totales de una tabla. La interlínea es 1.75rem, la del título de diálogo, que tiene el mismo tamaño (P5, AP-471).
- **Cuerpo** (400, 0.875rem/1.25rem): todo el texto de trabajo, las celdas y los campos.
- **Ayuda** (400, 0.8125rem/1.125rem): etiquetas de datos, detalles bajo una cifra y títulos de tabla.
- **Leyenda** (400, 0.75rem/1rem; 600 en los encabezados de tabla y las etiquetas de estado): el mínimo del panel es 12 px.
- **Importe** (Inter, 0.8125rem, dígitos tabulares): los importes en las tablas.
  - Hecho en la fase 3 del UX-08 (AP-474): `.importe` lleva la letra, el tamaño y los dígitos de `--conc-tipo-importe`, propiedad por propiedad, para que un total conserve su seminegrita. `.mono` hace lo mismo con `--conc-tipo-codigo`.
- **Código** (monoespaciada, 0.8125rem): lotes, vales, autorizaciones, asientos, documentos y huellas.

### Named Rules
**The Cifras Tabulares Rule.** Toda cifra lleva dígitos tabulares (`font-variant-numeric: tabular-nums`). En una tabla, va alineada a la derecha y sin partirse.

**The Un Solo Título Rule.** Cada pantalla tiene un único título de 1.75rem. Las secciones bajan a «Sección».

**The Tamaños En Tokens Rule** (UX-08, incremento 0). Ningún tamaño, peso, espaciado entre letras ni espacio se escribe a mano: van en `--conc-tipo-*`, `--conc-peso-*`, `--conc-espaciado-*` y `--conc-espacio-*`, y `npm run estilos` rechaza los sueltos. El texto va en rem, para respetar el tamaño de letra del navegador (1.4.4).

## Layout

### Espaciado
- **Escala de 4 px:** 4, 8, 12, 16, 20, 24, 32 y 40 (`--conc-espacio-*`). Los espacios van en px, para que la composición se mantenga cuando la persona agranda la letra.
- **Secciones:** 20 × 24 px de relleno y 24 px entre ellas.
- **Ritmo por plantilla** (UXM-10; UX-08, incremento 0):
  - del título al contenido, 24 px;
  - entre secciones, 24 px;
  - dentro de una sección, 12 px entre grupos y 8 px dentro de un grupo;
  - encima de un subtítulo, siempre más espacio que debajo.
- **Densidad de tablas** (UXM-11; UX-08: `.tabla--compacta` está hecha desde el incremento 2; que la persona la elija sigue pendiente):
  - cómoda, con filas de 40 px, la de hoy;
  - compacta, con filas de 32 px como mínimo (`--conc-alto-fila-compacta`; AP-474), para las listas largas (vales, errores, auditoría).

  Los objetivos táctiles siguen en 24 px como mínimo (2.5.8). La elección dura lo que la pestaña del navegador.

### Estructura de la página
- **Marco:**
  - un menú lateral fijo de 232 px;
  - a su derecha, una barra superior fija de 64 px;
  - debajo, el contenido, que es lo único que se desplaza. El foco nunca queda bajo la barra (2.4.11).
- **Anchos máximos del contenido:** 1240 px por defecto, 1320 px con panel lateral, 1600 px para tablas de datos y 960 px para lectura y formularios.
- **Márgenes de la página** (`--conc-margen-pagina`, a los lados del contenido y de la barra superior; AP-474):
  - desde 1024 px, 24 px arriba, 32 px a los lados y 48 px abajo;
  - de 720 a 1023 px, igual pero con 24 px a los lados;
  - por debajo de 720 px, 16 px con 32 px abajo, y la barra superior pasa a 12 px de relleno.
- **Hueco entre columnas** (`--conc-hueco-columnas`; AP-474, AP-475): entre una lista y su panel o su detalle, 24 px desde 1024 px y 16 px por debajo.
- **Plantillas** (UX-03):

| Plantilla | Uso |
|---|---|
| PL-A | El tablero |
| PL-B | Las listas |
| PL-C | El espacio del corte: banda de contexto, pestañas y contenido |
| PL-D | Una lista con su panel lateral |
| PL-E | Los formularios |

### Diseño responsive
- **Puntos de corte** (UXD-15):
  - `medio` en 720 px, `amplio` en 1024 px y `escritorio` en 1280 px;
  - en SCSS se usan `pc.desde` y `pc.hasta`, y en TypeScript, `PUNTOS_DE_CORTE` de `medidas.ts`;
  - no se escriben anchos a mano en `@media`.

| Ancho | Qué cambia |
|---|---|
| ≥ 1280 px | El panel lateral va al lado de la lista, como región y sin velo |
| 1024–1279 px | El panel lateral se abre encima, con velo. Las tablas anchas se desplazan dentro de su caja |
| 720–1023 px | Los formularios largos pasan a una columna. Los diálogos conservan su ancho, con un máximo del 90 % de la pantalla |
| < 720 px | El menú se oculta tras un botón y las migas se acortan. Los pares nombre–dato van en una columna. Los filtros se pliegan tras «Filtros (N)». Los diálogos van al ancho con 12 px de margen, el modal amplio ocupa la pantalla entera y «Más acciones» se abre como hoja inferior (UX-08, AP-472). Las listas clave pasan a filas apiladas (UX-08, incremento 6) |

- **Filas apiladas** (UXM-16; UX-08, incremento 6): por debajo de 720 px, errores, cruces, vales y archivos se muestran como filas apiladas, con identificador, estado, importe y una acción. Las demás tablas fijan su primera columna.
- **Tarjetas por liquidador:** por debajo de 720 px, «Salud del cruce» del Resumen va en una tarjeta por liquidador, con el nombre de cada dato encima de su valor. Sigue siendo una tabla para el lector de pantalla, y su sección deja de ser tarjeta para no anidarlas.
- **Reflujo:** a 320 px de ancho, la página no se desplaza a lo ancho (1.4.10).

## Elevation & Depth

El panel es plano, y la regla es firme. Las superficies se separan con un borde de 1 px y con el contraste entre Superficie y Papel gris, no con sombras. La sombra solo dice que algo queda encima del contenido.

### Shadow Vocabulary
- **Sombra fija** (`box-shadow: 0 -2px 8px rgb(5 36 63 / 8%)`): la barra de selección o de acciones fija al pie de una lista.
- **Sombra de panel** (`box-shadow: -8px 0 24px rgb(5 36 63 / 16%)`): el panel lateral que se abre encima.
- **Sombra de diálogo** (`--conc-sombra-dialogo`, `box-shadow: 0 8px 24px rgb(5 36 63 / 16%)`; UXM-17; UX-08): el diálogo y la hoja inferior, lo único que queda encima de todo.
- **Velo** (Tinta marina al 32 %): detrás de toda ventana modal.
- **Menús, selectores, calendario y aviso breve:** usan la elevación propia de Angular Material.

### Named Rules
**The Plano Por Defecto Rule.** Ninguna sección, tarjeta ni tabla lleva sombra en reposo. Si algo necesita destacarse, se usa un borde de acento de 3 px en el color de su estado, no una sombra.

## Shapes

- **Radios:**
  - 4 px para lo pequeño y los campos;
  - 8 px para controles, botones, menús, el calendario y alertas;
  - 12 px para secciones, diálogos y la parte de arriba de la hoja inferior;
  - píldora para las etiquetas de estado, los contadores y el avatar.
- **Bordes:** de 1 px.
- **Acentos de estado:** de 3 px (`--conc-acento-ancho`), en el color de barra de su estado. Van (AP-484):
  - a la izquierda en las alertas y en la etapa del banco del estado de cuenta (Advertencia mientras falte decidir, Éxito con la etapa lista);
  - abajo, por dentro, en la etapa en curso;
  - arriba, por dentro, en la tarjeta de grupo que pide acción (`.pide-accion`, en Advertencia).
- **Marcador del elemento activo del menú:** además del tono, lleva un filete de 3 px en Azul VERIS a la izquierda, por dentro (UXM-12; 4,68:1 sobre el blanco, medido por `npm run estilos`).
- **Círculos:** los marcadores de etapa (28 px) y el avatar.

## Components

Firmes y contenidos: controles de 40 px con radio de 8 px y una sola acción destacada por pantalla. Nada llama la atención sin motivo.
- Los componentes de Angular Material se ajustan solo con sus variables y sus `*-overrides()` en el tema, nunca con CSS sobre sus clases internas.
  - **Excepción registrada** (F19; AP-484). Material 22.3 no ofrece variable para estos cuatro ajustes, así que van sobre su clase interna, cada uno con su comentario. Se revisan al actualizar Material:
    1. `_tema.scss`, `.mat-mdc-dialog-container .mat-mdc-dialog-surface`: el diálogo entra subiendo 8 px.
    2. `_tema.scss`, `.hoja-de-acciones .mat-bottom-sheet-container`: la hoja inferior, hasta el 70 % del alto, con sombra de diálogo y 12 px de radio arriba. Material fija su sombra y el 80 %, y solo la redondea desde 600 px.
    3. `_tema.scss`, `.dialogo-pantalla-entera .mat-mdc-dialog-content`: en el modal a pantalla entera, el contenido ocupa el alto que queda.
    4. `_patrones.scss`, `.tabla .mat-mdc-button-base`: las acciones de una fila no se parten en dos líneas.

    Ninguna otra regla pisa una clase interna.
- Las piezas propias llevan el prefijo `conc-`.

### Buttons
- **Shape:** radio de 8 px, 40 px de alto y etiqueta en seminegrita (600). El texto es un verbo: «Cruzar», «Generar el archivo». Nunca «Aceptar» ni «OK» solos.
- **Principal** (`mat-flat-button`): relleno en Azul VERIS con texto blanco. **Una por pantalla:** es la acción que hace avanzar la tarea. Una ventana o un panel lateral abiertos llevan la suya. Dentro de una tabla o de una lista, la acción de cada fila va en secundario o en texto, nunca en principal.
- **Secundario** (`mat-stroked-button`): blanco, con Borde de control y texto en Tinta marina. Dos como máximo junto a la principal; el resto va en «Más acciones».
- **Texto** (`mat-button`): sin fondo, con texto en Azul VERIS intenso. Para acciones de fila, «Limpiar filtros» y «Cancelar». No se parte en dos líneas dentro de una tabla.
- **Peligro** (`boton-peligro`): relleno en Peligro (8,3:1 con el blanco). Solo como botón final de un diálogo que descarta, rechaza o anula. En la pantalla, la acción abre el diálogo.
- **Solo icono** (`mat-icon-button`, 40 × 40 px): cerrar, copiar o abrir un menú. Siempre con `aria-label`; si su icono no basta, con un tooltip que lo nombra.
- **Estados:**
  - **deshabilitado**: dice por qué, con un texto visible asociado por `aria-describedby`;
  - **en curso**: `disabledInteractive`; conserva el foco, anuncia `aria-disabled="true"` y su texto pasa a «Generando…», e ignora más pulsaciones;
  - **foco**: contorno de 2 px en Azul VERIS separado 2 px (en blanco dentro del menú).

### Tooltips
Explican un término o nombran un botón de solo icono. Nada más.
- **Piezas:** `conc-ayuda`, un botón «i» de 24 px junto al término, con el nombre «Qué es {término}»; y `matTooltip` en los botones de solo icono.
- **Cómo se abren:** con el puntero, con el foco del teclado y al tocar. Esc los cierra.
- **Qué no llevan nunca:** un error, un motivo de bloqueo ni una acción. Un texto que la persona necesita para decidir va escrito en la pantalla.
- **Sin `title` del navegador:** no se abre con el teclado ni al tocar.
- **Color:** fondo Tinta marina con texto blanco, en el paso Ayuda y con radio de 8 px.

### Navegación: menú lateral y marco
- **Menú lateral** (232 px, Azul VERIS):
  - **Logotipo:** va sobre una placa blanca de radio 8 px, para conservar sus colores.
  - **Grupos:** sin título, Resumen; **Insumos**, con Carga de archivos y Archivos recibidos; **Conciliación**, con Cortes, Corte reciente y Sobrantes; **Salidas**, con Histórico y Auditoría; **Configuración**, con Reglas por liquidador.
  - **Títulos de grupo:** en mayúsculas de 12 px con 0.08em de espaciado.
  - **Elementos:**
    - miden 40 px, con radio de 8 px y texto blanco en 500;
    - bajo el cursor pasan al Azul VERIS intenso;
    - el activo es blanco con texto en Tinta marina y en 600, con `aria-current="page"` y un filete de 3 px en Azul VERIS a la izquierda (UXM-12).
  - **Corte reciente:** la entrada del último corte se llama **«Corte reciente»**, con su liquidador y sus fechas (D5, AP-464).
- **Barra superior:** blanca, de 64 px y fija, con borde inferior, migas de pan y avatar con las iniciales.
- **Migas:** dicen dónde está la persona. Dentro de un corte: Cortes › Liquidador · periodo › Pestaña. El separador «›» es decorativo: el lector de pantalla no lo lee.
- **Estrecho:** por debajo de 720 px, el menú se abre con un botón (`mat-sidenav` en modo encima) y las migas se acortan.
- **Contexto que no se pierde** (UXM-13; UX-08, incremento 1):
  - las listas guardan sus filtros, su orden y su página en la URL;
  - «Volver» devuelve a la lista como estaba;
  - un enlace a otra pantalla del mismo corte conserva el corte.

### Pestañas del corte
- **Qué son:** enlaces con `aria-current="page"` para moverse entre las pantallas de un corte. No usan `mat-tab-nav-bar` ni `tablist` (AP-459).
- **Orden:** General, Estado de cuenta, Cruces, Errores, Sobrantes, Vales, Archivo para el ERP (solo para los roles que ven el ERP) y Reportes (AP-456, AP-458; «Exportables» hasta la AP-529).
- **La elegida:** fondo Azul VERIS suave, texto en Tinta marina y seminegrita.
- **En varias filas:** van en una fila si caben y en dos si no, en todos los anchos. Nunca se desplazan a lo ancho.
- **Contador:** una píldora de 20 px con la cifra que da el servidor. Va en Peligro si hay algo pendiente y en neutro si es cero, y forma parte del nombre del enlace («Errores, 3 abiertos»).
- **Teclado:** Tab recorre los enlaces e Intro abre. Al cambiar de pestaña, el foco va al `h1`.
- **Banda de contexto** (`conc-banda-de-contexto`, UXC-37; UX-08, incremento 4, con el `h1` de cada pestaña; AP-472): liquidador, periodo, etapa y estado del corte en una sola línea, encima de las pestañas.

### Reportes del corte
- **Qué reúne:** todos los Excel del corte, en tres grupos por quién los usa: «Para el banco», «Para el ERP y contabilidad» y «Para el control del corte» (AP-529). La ruta sigue siendo `/exportables`. El archivo para el ERP tiene su propio ciclo y aquí solo se enlaza; el Excel de Vales se queda en Vales, porque sale con sus filtros.
- **Para el banco** lleva solo lo que se envía al liquidador. Un reporte con datos de AX va en «Para el ERP y contabilidad».
- **Cada fila:** nombre, qué trae en una frase, formato y «Descargar». Lo que trae sale del contrato, no se inventa.
- **Todavía no se puede bajar:** queda a la vista, deshabilitado, con su motivo («Falta decidir 2 cruces») y un enlace a donde se resuelve. El que el rol no puede bajar no se muestra.
- **Al descargar:** solo ese botón dice «Preparando…» y conserva el foco. El error va en su fila, con «Volver a intentar». Al terminar, un aviso breve; si el servidor lo archiva, el historial se actualiza solo.
- **En las demás pantallas:** General lleva una línea con el enlace. Estado de cuenta conserva el libro de cuadre y la plantilla en su cabecera, porque ahí se trabajan.

### Tablero (Resumen)
Usa **solo los campos que devuelve el servidor** (`trabajoPendiente` y, por liquidador, `estadoCorte`, `semaforo`, `pctCruce`, `errores`, `debiles`, `sobrantes`, `estadoCuenta` y `numeroDiarioAx`). No añade indicadores, totales ni gráficos (UX-08, incremento 3).
- **Cabecera:** el título «Resumen de conciliación», el selector de semana a la derecha y una línea que dice qué semana se ve.
- **Qué requiere acción:**
  - va arriba y a todo el ancho;
  - las tareas se agrupan por corte, con el liquidador y el periodo como encabezado y una fila por tarea, con su número y su enlace;
  - si no hay tareas, un estado vacío en Éxito: «No tiene trabajo pendiente».
- **Liquidadores:**
  - una fila por liquidador: nombre y periodo, estado del corte, semáforo, cruce (porcentaje y barra), errores, cruces por confirmar y sobrantes;
  - cada cifra lleva a su pestaña;
  - el estado de cuenta va como «N de M liquidaciones conciliadas», junto con el documento del ERP;
  - los ceros van en texto secundario, para que destaque lo que no es cero.
- **Semáforo:** cómo se calcula va plegado en un `<details>`.
- **Auditor:** ve los mismos datos, sin imperativos («Hay 3 errores abiertos», no «Resuelva 3 errores»).
- **Sin tarjetas de cifra:** se retiran (D2, AP-464; `conc-tarjeta-de-cifra` y `.cifras-de-la-pantalla` se borraron en el incremento 2, AP-472).

### Tablas financieras
Modificador común `.tabla--financiera` de `.tabla`, con la densidad `.tabla--compacta` (UXC-34; UX-08). Hecho en el incremento 2 con su primer uso, Errores; el resto de tablas pasa en el incremento 4 (AP-472). Reglas para todas las pantallas:
1. **Importes:**
   - a la derecha, con dígitos tabulares;
   - la moneda en el encabezado de la columna;
   - el mismo número de decimales en toda la columna;
   - cada importe lo formatea `conc-importe` (UXC-33), que solo da formato a lo que llega del servidor.
2. **Diferencias:**
   - llevan signo, icono y palabra («−45,10 de menos»);
   - van en Peligro solo si no cuadran;
   - un cero va en texto secundario, sin color.
3. **Encabezado y primera columna fijos.** La primera columna es el identificador: vale, liquidación o archivo. Los códigos van en monoespaciada.
   - Las tablas de lista (Cortes, Archivos recibidos, Auditoría, Histórico y Usuarios) usan esta misma base, dentro de `.caja-tabla--larga`. Las tablas pequeñas de un panel o de una sección, no.
   - Si la fila tiene un detalle en el panel lateral, lo abre su identificador: en Errores, el vale abre el rastro. Su nombre accesible empieza por el texto visible («916583: ver el rastro del error») (F39; AP-486).
4. **Orden de las columnas:** primero las que deciden y después el detalle. En el estado de cuenta, «Valor a pagar», «Acreditado», «Diferencia» y «Resultado» van antes que el cálculo, que se despliega en la misma fila.
5. **Pie de totales:** en el paso «Dato», solo si el contrato trae los totales. El panel no suma.
6. **Acciones de fila:** una visible por fila; el resto, en «Más acciones» (`conc-acciones-de-fila`, que es un `mat-menu`, u hoja inferior en el estrecho).
   - En Cortes, la visible es «Preparar» si se puede y, si no, «Ver corte», con el mismo ancho en todas las filas: el menú queda siempre en el mismo lugar. El motivo de no poder preparar va bajo «Archivos por preparar», no junto al botón.
7. **Diagnóstico:** en una línea, con puntos suspensivos. El detalle va en el panel lateral. En Errores, el motivo y el diagnóstico van en una sola columna, «Motivo y diagnóstico», con el motivo en seminegrita (F5; AP-486).
8. **Filas:**
   - la fila elegida lleva fondo Azul VERIS suave y borde, con la casilla marcada o `aria-selected`;
   - la fila bajo el cursor lleva el gris de siempre;
   - las filas miden 40 px, o 32 px en la densidad compacta.
9. **Desplazamiento:** la celda no se parte. La tabla se desplaza dentro de su caja, nunca la página, con un alto mínimo de la caja para ventanas bajas o con zoom.
10. **Vacío, cargando y error:**
    - vacío: `conc-estado-vacio`;
    - cargando: `conc-cargando forma="tabla"`, con líneas de esqueleto;
    - error: `conc-diagnostico`.

11. **Con el panel al lado** (desde 1280 px): quedan el identificador, el estado y lo que decide. Las demás columnas, y la casilla, llevan `.secundaria` o se ocultan solas mientras `.lista-con-panel` tiene el panel abierto, y vuelven al cerrarlo; las acciones de la fila están en el pie del panel.
    - Errores: vale, estado, valor del liquidador y diferencia. Archivos recibidos: nombre, estado y monto. Auditoría: número, fecha y evento. Vales: vale, estado y valor.
12. **Orden:** desde la cabecera, con un botón dentro del `th` (`th[conc-ordenable]`), `aria-sort` en la columna que ordena y una flecha que dice el sentido. Ordena el servidor la lista entera; en una columna que la API no ordena no se ofrece. El orden va en la dirección y al cambiarlo se vuelve a la primera página.
13. **Paginación** (`conc-paginacion`): el rango con el total del servidor, «Filas por página» (50, 100 y 200) en las listas que pagina el servidor, y Primera, Anterior, Siguiente y Última. Con más de cinco páginas, el número es un campo para saltar a otra. Al cambiar de página, la tabla vuelve arriba. Por debajo de 720 px, el rango va arriba y los botones debajo.

El encabezado va en la Cabecera de tabla, con texto secundario de 12 px en seminegrita. Las filas van separadas por una línea del Separador.

### Formularios y filtros
- **Campo** (`mat-form-field` con contorno):
  - 40 px de alto, texto de 0.875rem y etiqueta siempre visible (`mat-label`); nunca el marcador de posición como etiqueta;
  - «(obligatorio)» en el texto de la etiqueta, no solo un asterisco;
  - la ayuda va debajo (`mat-hint`) y el error ocupa su lugar;
  - con el foco, la etiqueta pasa al Azul VERIS intenso;
  - la etiqueta flotante se ve a 12 px, el mínimo del panel. Material la dibuja a 0,75 de `outlined-label-text-populated-size`, que por eso vale 1rem (F40; AP-486).
- **Importes en un campo:** aceptan coma decimal y se muestran con punto de miles y dos decimales. El panel no convierte el importe a número para calcular.
- **Formulario:**
  - una columna; dos solo en formularios largos desde 1024 px; ancho máximo de 960 px;
  - los campos opcionales, al final;
  - las acciones, al final y a la derecha: «Cancelar» y la acción principal.
- **Validación:**
  - se valida al salir del campo y al enviar, nunca mientras se escribe;
  - el error va junto al campo, con icono y texto que dice qué falta y cómo corregirlo («Escriba el motivo: es obligatorio.»);
  - al enviar con errores, el foco va al primer campo con error (`conc-dialogo`; D-F3-1, AP-474). Los formularios del panel son cortos y no llevan resumen de errores;
  - el botón principal no se deshabilita sin decir por qué.
- **Error del servidor:** va en tres partes encima de las acciones (`conc-diagnostico`). **Lo escrito no se pierde.**
- **Filtros** (`conc-filtros`):
  - **Disposición:** una fila de campos compactos de 12rem y chips, seguida de «Limpiar filtros», con el resumen de los filtros activos debajo («3 filtros activos: Estado: Abierto · …»), que se anuncia por `role="status"`.
  - **Cuándo se aplican:** un selector o un chip, al cambiar; un campo de texto, al pulsar Intro o al salir del campo, nunca en cada tecla.
  - **Dónde se guardan:** en la URL (UXM-13).
  - **«Limpiar filtros»:** solo aparece si hay alguno activo, y devuelve el foco al primer filtro.
  - **Por debajo de 720 px:** se pliegan tras «Filtros (N)», con `aria-expanded`.
  - **Sin resultados:** `conc-estado-vacio` del tipo `sin-resultados`, con «Limpiar filtros».
- **Chips de filtro:** muestran los filtros aplicados y se quitan uno a uno.

### Estados de conciliación
- **Catálogo:** uno solo, `catalogo-de-estados.ts`. Cada estado tiene papel, icono y etiqueta. Este sistema no añade ni quita estados: son los del UX-01 (`05-estados-de-los-procesos.md`).
- **Etiqueta de estado** (`conc-estado`):
  - una píldora de 24 px de alto, con icono de 15 px y texto de 12 px en seminegrita, en el texto oscuro de su papel sobre su contenedor;
  - siempre lleva tres señales: icono, texto y color;
  - no es un botón: si sirve para filtrar, se usa un chip;
  - un código que el catálogo no conoce se muestra tal cual, con el papel neutro;
  - el código interno no va en `title`.
- **Estados por dominio:**

| Dominio | Estados (texto visible) y papel |
|---|---|
| Archivo | Recibido, En proceso, Validado (Información) · Procesado (Éxito) · Repetido (Advertencia) · Rechazado, Falló el proceso (Peligro) · Anulado (Neutro) |
| Corrida | En proceso (Información) · Completada (Éxito) · Falló (Peligro) · Cancelada, Anulada (Neutro) |
| Corte | Abierto (Información) · Conciliado con el banco (Éxito) · Cerrado (Neutro) |
| Liquidación frente al banco | Por confirmar, Acreditación con otro monto, Varias acreditaciones posibles (Advertencia) · Sin acreditación (Peligro) · Pendiente legítimo (Neutro) · Conciliada con el banco, Conciliada con diferencia (Éxito) |
| Vale | Leído, sin cruzar, Pendiente legítimo, Exportado (Información) · Por confirmar, Sobrante (Advertencia) · Con error (Peligro) · Conciliado, Contabilizado (Éxito) · Rechazado por el liquidador, Anulado (Neutro) |
| Error | Abierto → En investigación → En reproceso → Resuelto: conciliado · Resuelto: sobrante · Descartado |
| Archivo para el ERP | Generado, Entregado al ERP (Información) · Contabilizado (Éxito) · Rechazado por el ERP (Peligro) · Anulado (Neutro) |

- **Pasos del corte:** la franja de las cuatro etapas del corte (preparar, decidir con el banco, conciliar con las cuentas por cobrar y cerrar).
  - Cada paso tiene un marcador circular de 28 px: neutro si está pendiente, en Éxito si está hecho y en Azul VERIS si está en curso.
  - El paso en curso lleva fondo Azul VERIS tenue y un filete inferior de 3 px.
  - Los pasos van en fila cuando caben (contenedor de 46rem o más) y uno bajo otro cuando no.
  - Por debajo de 720 px van plegados en una línea con el paso actual, «Etapa 4 de 4: Cerrar el corte», que los despliega. Con el corte cerrado: «Las 4 etapas están listas».
- **Ecuación de control:** la sección que demuestra que el corte cuadra.
  - Arriba, el veredicto con icono: «cuadra» en Éxito o «no cuadra» en Peligro, en el paso Subtítulo.
  - Debajo, las cifras de la ecuación en una rejilla, en el paso Dato. La diferencia se destaca en Peligro cuando existe.
  - Se muestra siempre, también cuando cuadra.
- **Línea de estado de proceso** (`conc-proceso`, UXC-35, UXM-14; UX-08). Desde el incremento 2, `conc-proceso` pone la barra y el anuncio comunes de la carga, la corrida y el reproceso; el texto lo pone cada pantalla y el fallo sigue en su aviso. Siguen pendientes la exportación, «desde cuándo» y «Volver a intentar» dentro de la línea (AP-472):
  - para la carga, la corrida y la exportación;
  - va bajo el título, siempre en el mismo sitio;
  - dice qué pasa (icono y estado), desde cuándo (la hora del servidor), qué sigue y, si falló, qué hacer, con «Volver a intentar»;
  - el avance se anuncia por `role="status"` solo al cambiar de fase y cada 25 %;
  - la espera de una corrida en cola se muestra con el texto que trae el servidor.
- **Cargando:** `conc-cargando` dibuja líneas de esqueleto con la forma del contenido (`tabla` o `detalle`; sin `tarjetas` desde D2, AP-473). No hay rueditas sueltas en el centro de la pantalla.
- **Vacío** (`conc-estado-vacio`): tiene cuatro tipos, `vacio`, `exito`, `sin-resultados` y `sin-periodo`, cada uno con su icono, un texto que dice por qué está vacío y una acción si la hay.

### Mensajes, alertas y notificaciones
- **Alerta** (`conc-alerta`):
  - **Forma:** borde de acento de 3 px a la izquierda, radio de 8 px, texto oscuro del estado sobre su contenedor, título en seminegrita, texto que dice qué pasa y qué hacer, y una acción opcional.
  - **Variantes:**
    - de pantalla, bajo el encabezado;
    - en línea, dentro de su sección;
    - regla, en Información;
    - fija del marco, en Advertencia, para el aviso de datos sintéticos (DEC-059).
  - **Cuántas:** una alerta de pantalla a la vez; si hay varias, se agrupan («3 avisos»). Como mucho un bloque de advertencia o peligro a pleno contenedor por pantalla.
  - **Cerrar:** solo se cierran las informativas. Una advertencia o un peligro desaparecen cuando se resuelve la causa.
  - **Anuncio:**
    - si aparece después de cargar la pantalla, por `role="status"`;
    - si es un error que bloquea, por `role="alert"`;
    - si ya estaba al cargar, no se anuncia.
- **Mensajes de error:**

| Nivel | Pieza | Cuándo |
|---|---|---|
| Campo | `mat-error` | Un valor no válido |
| Formulario | Resumen de errores arriba del formulario | Al enviar con errores |
| Bloque o pantalla | `conc-diagnostico` dentro de una alerta de peligro | La API falló o el archivo se rechazó |
| Sesión vencida | La pantalla de acceso, con el aviso «Su sesión venció» y la vuelta a la pantalla de antes | 401 |

- **`conc-diagnostico`** dice en tres partes qué pasó (en lenguaje contable), por qué (si se sabe) y qué hacer. El detalle técnico va plegado en «Detalle para soporte», con un botón para copiarlo. Los textos de la carga nacen en el backend: la pieza los presenta, no los inventa.
- **Aviso breve** (`MatSnackBar`):
  - **Uso:** solo confirma que algo terminó bien y que no queda nada por hacer («Se rechazó el cruce»). Los errores van en línea.
  - **Si queda un paso**, no va aquí: va en una `conc-alerta` en la pantalla, con la acción de ese paso, y sigue a la vista hasta que se haga. Sale de los datos del servidor, así que al recargar sigue ahí si sigue siendo cierta.
  - **Dónde y cuánto:** abajo a la derecha (abajo al centro en el estrecho) durante 6 s.
  - **Nunca es la única señal:** la pantalla también cambia (la fila se actualiza, el contador baja).
  - **Accesibilidad:** se anuncia como `polite` y no roba el foco. Ofrece «Cerrar»; «Deshacer» solo si el backend lo ofrece.
  - **Color:** fondo Tinta marina con texto blanco.
- **Sin avisos emergentes por cambios de estado** (UXM-15; comprobado en la fase 3 del UX-08, AP-474): los procesos que la persona no está mirando no interrumpen. Cambian su línea de estado y el contador del menú o de la pestaña.

### Ventanas contextuales: reglas comunes
**Primero la página.** Confirmar un cruce, preparar un corte, filtrar o desplegar un cálculo se hacen sin ventana. Una ventana aparece solo para una de tres cosas (AP-462):
- proteger una decisión;
- comparar sin perder el contexto;
- rellenar un formulario.

| Patrón | Para qué | Medida | Pieza |
|---|---|---|---|
| Modal central pequeño | Confirmar una operación con efecto | 32rem | `MatDialog` y `conc-confirmacion` (función `confirmar()`) |
| Modal central mediano | Un formulario pequeño o una acción irreversible que pide motivo | 40rem | `MatDialog` y `conc-dialogo-con-justificacion` |
| Modal amplio | Comparar varias filas o un formulario largo | 60rem, como máximo el 90 % del ancho | `MatDialog` (`ANCHO_DE_DIALOGO.grande`) |
| Panel lateral | Consultar un detalle sin perder la lista | 320–420 px | `conc-panel-lateral` |
| Panel lateral amplio | Solo el rastro del error y la liquidación con su movimiento | 560 px | `conc-panel-lateral`, variante amplia |
| Hoja inferior | Solo listas cortas, por debajo de 720 px | Hasta el 70 % del alto | `MatBottomSheet` y `conc-hoja-de-acciones` |

Las reglas siguientes valen para todas las ventanas.
- **Anatomía:** tres partes separadas por un borde de 1 px, con un armazón común, `conc-dialogo` (UXC-38; UX-08). Se abre con `abrirDialogo()`, que pone el ancho, el alto y el «nunca dos a la vez».
  1. **Encabezado:** un sobretítulo opcional con el contexto, en Ayuda y texto secundario («Vale V-000529 · Valor distinto en el ERP»); el título en `h2` con el paso «Título de diálogo», que nombra la acción o el objeto («Rechazar el cruce del vale V-000501»); y el botón de cerrar, de solo icono, con `aria-label="Cerrar"`.
  2. **Contenido:** qué se hace, sobre qué y con qué consecuencia, y después los campos. Se desplaza por dentro, y la ventana nunca pasa del alto de la pantalla menos 32 px por lado.
  3. **Acciones:** al pie, a la derecha. La secundaria primero («Cancelar») y la principal al final. El botón de peligro solo como acción final de una ventana que descarta, rechaza o anula.
- **Foco:**
  - **al abrir**, va al primer campo, o a la acción segura si no hay campos; **nunca al botón de peligro**; en un panel, al botón de cerrar;
  - **dentro**, el modal y el panel encima atrapan el Tab (`cdkTrapFocus`, que `MatDialog` ya trae); el panel al lado no;
  - **al cerrar**, el foco vuelve al control que abrió la ventana. Si ese control ya no existe, va al encabezado de la sección; si un modal sustituyó a un panel que estaba encima, vuelve a la fila de origen.
- **Cierre:**
  - Esc, el botón de cerrar y el velo cierran la ventana de arriba;
  - «Cancelar» cierra sin efecto;
  - mientras se guarda, la ventana no se cierra con Esc ni con el velo.
- **Confirmaciones:**
  - una ventana confirma una sola vez: nunca se abre un «¿Seguro?» sobre otra ventana;
  - si la acción no se puede deshacer, lo dice en una alerta de advertencia o peligro dentro del contenido («No se puede deshacer»);
  - cuando el backend pide justificación, el motivo es un campo obligatorio, con su longitud mínima solo si el backend la exige;
  - un diseño que depende de algo que no existe se marca como tal, como «Cerrar el corte», que depende de UXA-16 y del backend.
- **Sin ventanas anidadas:** nunca hay dos ventanas modales a la vez (lo hace cumplir `conc-dialogo`).
  - Un panel **encima** se cierra antes de abrir un modal.
  - Un panel **al lado** (desde 1280 px) puede quedar debajo de un modal y sigue abierto al cerrarlo.
  - Una acción irreversible dentro de un panel se confirma **dentro del mismo panel** (UXM-21; UX-08, incremento 4).
  - Una decisión sobre el registro abierto en un panel se toma dentro del mismo panel, como un paso que reemplaza su pie; nunca con una ventana encima.
- **Carga:**
  - si la ventana necesita datos (las candidatas, el detalle), abre con su encabezado y muestra en el contenido las líneas de esqueleto de `conc-cargando`, con la forma de lo que viene; las acciones que dependen de esos datos esperan;
  - al guardar, el botón principal pasa a «en curso» con su texto («Rechazando…»), sin mover el foco.
- **Error:**
  - si falla la carga de datos, el contenido muestra `conc-diagnostico` con «Volver a intentar», y la ventana sigue abierta;
  - si falla el guardado, el error en tres partes aparece dentro de la ventana, encima de las acciones; la ventana no se cierra y **lo escrito se conserva**.
- **Pérdida de información** (UXM-22; UX-08):
  - si un formulario tiene texto escrito, Esc, cerrar, el velo o «Cancelar» no lo pierden;
  - aparece un aviso **dentro de la misma ventana**, en Advertencia: «Tiene un texto escrito. Si cierra, se pierde.», con «Seguir escribiendo» (que recibe el foco) y «Descartar y cerrar»;
  - para salir de una pantalla con trabajo a medias, se usa la guarda `salida-confirmable`, como en la carga («¿Salir y cancelar la carga?»).
- **Semántica:** `role="dialog"`, `aria-modal="true"` y `aria-labelledby` que apunta al título. El panel al lado es `role="region"` con su título.
- **Movimiento:** 200 ms al entrar, con la curva única (`cubic-bezier(0.2, 0, 0, 1)`): el modal sube 8 px, el panel se desliza 24 px y la hoja sube. Con `prefers-reduced-motion`, sin movimiento.

### Modales centrales
- **Cuándo:**
  - **Pequeño (32rem):** confirmar una operación con efecto. Ejemplos: «Reprocesar los pendientes», «Confirmar 2 cruces», «Confirmar los cruces exactos», «Derivar 1 sobrante a otras cuentas por pagar», «Marcar el archivo como entregado», «Confirmar las liquidaciones que cuadran», «Desactivar a un usuario», «¿Salir y cancelar la carga?», «Su sesión está por cerrarse».
  - **Mediano (40rem):** un formulario pequeño o una acción irreversible con motivo. Ejemplos: «Descartar 1 error», «Rechazar el cruce» propuesto, «Devolver el sobrante a errores», «Registrar el documento del ERP» y «Anular el archivo para el ERP».
- **Comportamiento:** centrado, sobre el velo, con radio de 12 px y la sombra de diálogo. El foco va a «Cancelar» cuando la ventana solo confirma, y al campo cuando pide un dato.
- **Al enviar** (`confirmar({ guardar })`): el botón dice «Guardando…» o su verbo, la ventana no se cierra y una segunda pulsación no envía otra vez. Si falla, el error va dentro, sin perder lo escrito ni lo marcado.
- **Contenido:** el objeto de la acción con sus datos del servidor (vale, importe, número de elementos). Si la acción no se puede deshacer, una alerta lo dice antes de los campos.
- **Móvil:** por debajo de 720 px, al ancho de la pantalla con 12 px de margen.

### Paneles laterales (drawers)
- **Cuándo:** consultar un detalle sin perder la lista. Ejemplos:
  - el archivo recibido (Archivos recibidos e Histórico);
  - la liquidación con su movimiento bancario (Estado de cuenta, amplio);
  - el rastro del error (Errores, amplio);
  - la vista rápida del vale (Vales);
  - el evento de auditoría, con el antes y el después.

  El detalle completo del vale sigue siendo su página, con su dirección propia.
- **Medidas:** 320–420 px. El amplio, de 560 px, es **solo** para el rastro del error y la liquidación (UXM-18, AP-462). Al lado de la lista cede ancho, hasta 420 px, para que a esta le queden 520 px.
- **Comportamiento** (`conc-panel-lateral`):
  - desde 1280 px va al lado de la lista, como región, sin velo y sin atrapar el foco; la lista sigue visible y se puede usar, y el contenido pasa a 1320 px;
  - por debajo de 1280 px se abre encima, desde la derecha, con velo y la sombra de panel, y atrapa el foco;
  - al abrirse, en los dos casos, el foco va a su botón de cerrar; al cerrarse, vuelve a lo que lo abrió (F14; AP-484);
  - al lado de la lista, entra entero en la vista al abrirse, con su pie. Si su contenido crece después, se vuelve a encajar hasta que la persona use la rueda, el teclado o el puntero (F38 y F45; AP-486).
- **Anatomía:** el encabezado lleva el tipo de objeto como sobretítulo y el título con su identificador y su estado («V-000501 · Por confirmar»). El contenido va en fichas de nombre–dato y tablas cortas; las acciones del objeto van al pie.
  - El sobretítulo va en Ayuda y Texto secundario, y el título en «Título de diálogo». El nombre del panel para el lector de pantalla es el sobretítulo seguido del título (F14; AP-484).
  - El encabezado y el pie quedan fijos, por encima del contenido que se desplaza, también de la cabecera fija de sus tablas.
- **Navegación:** «Anterior» y «Siguiente» van en la cabecera (`conc-navegacion-de-panel`) y recorren la página visible de la lista sin cerrar el panel, con la posición («3 de 12») y su anuncio para el lector de pantalla. El registro abierto va en la dirección (`?rastro=`, `?vale=`, `?liquidacion=`), sin una entrada nueva en el historial.
- **Confirmación dentro del panel:** una acción irreversible, como «Anular el archivo…», despliega dentro del panel el motivo y el botón de peligro, con «Cancelar». No abre un modal encima.
- **Decidir dentro del panel** (`conc-paso-de-decision`): «Aceptar la diferencia», «Conciliar con sus líneas» y «Elegir el pago». Las que solo piden un motivo usan `conc-paso-con-motivo`: «Aceptar con diferencia», «Rechazar el cruce» y «Ninguno es el pago» de la liquidación, y «Anular el archivo» recibido.
  - El paso va después del contenido y reemplaza las acciones del pie. Desde la fila, la acción abre el panel con el paso abierto.
  - El foco va al primer campo. «Cancelar» o Esc dejan el paso sin cerrar el panel y devuelven el foco a su botón. Con texto escrito avisan Esc, «Cancelar», cerrar el panel, abrir otra fila y cambiar de pantalla.
  - Una acción sin motivo, como «Tomar» o «Confirmar», no cierra el panel: el resultado o el error sale en él.
  - El error va dentro del paso y lo escrito se conserva.
- **Móvil:** por debajo de 720 px, encima y a todo el ancho, el normal y el amplio.

### Modales amplios
- **Cuándo:** comparar varias filas lado a lado o rellenar un formulario largo. Ejemplos:
  - «Generar el archivo para el ERP»: a la izquierda, la fecha contable (abre vacía) y «Antes de generar», primero lo que hay que decidir; a la derecha, el control contable y las primeras líneas. La ventana ya es la confirmación: no abre otra. Se ofrece desde 1024 px;
  - «Elegir la cuenta por cobrar»: las candidatas, con lo que no coincide marcado en la misma fila;
  - «Diferencias entre versiones» de las reglas por liquidador (UXM-24; hoy es una sección de la página).
- **Medidas:** 60rem, como máximo el 90 % del ancho de la pantalla, y el alto de la pantalla menos 32 px por lado.
- **Contenido:**
  - arriba, el objeto de referencia (la liquidación, el vale);
  - debajo, la tabla de candidatas con su selección (radio) y las mismas reglas de tabla financiera;
  - al final, los campos, como la justificación de la diferencia.

  La tabla se desplaza dentro del contenido, y el encabezado de la ventana y sus acciones quedan fijos.
- **Móvil:** por debajo de 720 px ocupa la pantalla entera, sin radio. Las candidatas pasan a filas apiladas.

### Hoja inferior (móvil)
- **Cuándo:** solo por debajo de 720 px y solo para listas cortas: las «Más acciones» de una fila y elegir un filtro (UXM-19, AP-462). Nunca para formularios, comparaciones ni confirmaciones.
- **Pieza:** `MatBottomSheet`, con `conc-hoja-de-acciones`, que solo abre `conc-acciones-de-fila` (UXC-39; UX-08). Desde 720 px, la misma lista es un `mat-menu`. Elegir un filtro en la hoja sigue pendiente.
- **Anatomía:**
  - un asa de 36 × 4 px;
  - el título en «Título de diálogo» («Más acciones de V-000517»);
  - el botón de cerrar;
  - las opciones como filas de 48 px.

  Radio de 12 px arriba, sombra de diálogo y velo. Como máximo, el 70 % del alto; si no cabe, se desplaza por dentro.
- **Comportamiento:**
  - el foco va a la primera opción que responde, no al botón de cerrar (F16; AP-484);
  - Esc, el velo o la X la cierran, y el foco vuelve a «Más acciones»;
  - elegir una opción cierra la hoja y ejecuta la acción. Si la acción necesita confirmación, la hoja se cierra antes de abrir el modal.

## Do's and Don'ts

### Do:
- **Do** usar solo los tokens `--conc-*` para color, tipo, radio, espacio y medidas, con `var()` desde cada componente.
- **Do** acompañar cada estado de icono y texto, con el color de su papel (texto oscuro sobre contenedor claro).
- **Do** mostrar una sola acción principal rellena por pantalla y explicar con texto por qué está deshabilitada una acción.
- **Do** alinear los importes a la derecha con dígitos tabulares, y mostrar la ecuación de control también cuando cuadra.
- **Do** separar las superficies con un borde de 1 px sobre Papel gris y reservar la sombra para lo que queda encima.
- **Do** mantener el foco visible de 2 px en Azul VERIS, separado 2 px, y respetar `prefers-reduced-motion` (las duraciones de 120 ms y 200 ms pasan a 0).
- **Do** ajustar Angular Material solo con sus variables y sus `*-overrides()` en el tema.
- **Do** hacer en la página lo que no necesita ventana, y devolver el foco a lo que abrió una ventana al cerrarla.
- **Do** conservar lo escrito cuando falla el servidor o cuando la persona intenta cerrar con texto escrito.

### Don't:
- **Don't** escribir colores, tamaños, espacios ni radios sueltos en un componente.
- **Don't** usar el Azul VERIS como texto sobre Papel gris, sobre la fila elegida ni sobre una alerta: ahí va el Azul VERIS intenso.
- **Don't** usar los colores de barra para texto.
- **Don't** usar el `title` del navegador, ni poner en un tooltip un error, un motivo de bloqueo o una acción.
- **Don't** cargar fuentes ni iconos de Internet: la letra la sirve el panel y los iconos son SVG propios (`conc-icono`).
- **Don't** poner sombra a secciones, tarjetas o tablas en reposo.
- **Don't** dejar que la página se desplace a lo ancho: la tabla se desplaza dentro de su caja.
- **Don't** usar el botón de peligro fuera del diálogo final de una acción que descarta, rechaza o anula, ni ponerle el foco inicial.
- **Don't** abrir dos ventanas modales a la vez ni un diálogo sobre otro.
- **Don't** usar la hoja inferior para formularios ni confirmaciones, ni por encima de 720 px.
- **Don't** mostrar avisos emergentes por cambios de estado de procesos que la persona no está mirando.
- **Don't** poner más de un bloque de advertencia o peligro a pleno contenedor en una pantalla.
- **Don't** usar la monoespaciada para importes (D1 = B).
- **Don't** calcular, sumar ni inventar cifras en el panel: se muestran las del servidor.
- **Don't** crear una identidad visual propia mientras VERIS no entregue su guía (UXD-14, Q-61).

## Accesibilidad (WCAG 2.2 AA)

Esta sección amplía el formato DESIGN.md. El detalle está en UX-02 (`docs/ux-ui-redesign/02-design-system/05-guia-de-accesibilidad.md`).

| Criterio | Cómo se cumple |
|---|---|
| 1.3.1 Información y relaciones | Títulos en orden (un `h1`, secciones en `h2`). Tablas con `caption` y encabezados `scope`. Campos con su etiqueta |
| 1.4.1 Uso del color | Estados con icono y texto. Diferencias con signo y palabra. Fila elegida con borde y casilla. Elemento activo del menú con marcador de forma. Pestaña elegida con seminegrita y `aria-current` |
| 1.4.3 y 1.4.11 Contraste | Cada par de tokens, comprobado por `npm run estilos`: 4,5:1 para el texto, 3:1 para las barras, los bordes que informan y el foco |
| 1.4.4, 1.4.10 y 1.4.12 Tamaño, reflujo y espaciado | Texto en rem. Sin desplazamiento a lo ancho a 320 px. Alturas mínimas, no fijas |
| 2.1.1 Teclado | Todo se hace con el teclado: Tab, Mayús+Tab, Intro, Espacio y Esc en las ventanas y los menús |
| 2.4.3 Orden del foco | El de la lectura. En las ventanas, foco atrapado y devuelto al cerrar |
| 2.4.7 y 2.4.11 Foco visible y no tapado | Anillo de 2 px separado 2 px, nunca bajo la barra superior ni bajo una barra fija |
| 2.5.8 Tamaño del objetivo | 24 × 24 px como mínimo, también en la densidad compacta |
| 3.3.1 a 3.3.3 Errores | Error junto al campo, en texto, con qué hacer. Resumen al enviar |
| 4.1.2 Nombre y función | Botones de solo icono con `aria-label`. Contadores dentro del nombre del enlace. `role="dialog"` y `aria-modal` en las ventanas |
| 4.1.3 Mensajes de estado | `role="status"` para resultados y avance (al cambiar de fase y cada 25 %). `role="alert"` solo para errores que bloquean. Una región por tipo y por pantalla, salvo la línea de estado, que tiene una por proceso |
| Saltar al contenido | El primer enlace de cada página; tras navegar, el foco va al `h1` |
