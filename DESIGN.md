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
  borde-zona: "#b3d4f0"
  sobre-marca: "#ffffff"
  texto-secundario: "#5a6576"
  papel-gris: "#f5f6f8"
  superficie: "#ffffff"
  borde: "#e3e6eb"
  borde-control: "#d5dae1"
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
    fontFamily: "system-ui, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif"
    fontSize: "1.75rem"
    fontWeight: 700
    lineHeight: "2.25rem"
    letterSpacing: "-0.01em"
  titulo-dialogo:
    fontFamily: "system-ui, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif"
    fontSize: "1.25rem"
    fontWeight: 600
    lineHeight: "1.75rem"
  subtitulo:
    fontFamily: "system-ui, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif"
    fontSize: "1rem"
    fontWeight: 600
    lineHeight: "1.5rem"
  cuerpo:
    fontFamily: "system-ui, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif"
    fontSize: "0.875rem"
    fontWeight: 400
    lineHeight: "1.25rem"
  ayuda:
    fontFamily: "system-ui, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif"
    fontSize: "0.8125rem"
    fontWeight: 400
    lineHeight: "1.125rem"
  leyenda:
    fontFamily: "system-ui, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif"
    fontSize: "0.75rem"
    fontWeight: 400
    lineHeight: "1rem"
  importe:
    fontFamily: "ui-monospace, 'Cascadia Mono', 'SFMono-Regular', Consolas, monospace"
    fontSize: "0.8125rem"
    fontFeature: "tnum"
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
  tarjeta-de-cifra:
    backgroundColor: "{colors.superficie}"
    rounded: "{rounded.tarjeta}"
    padding: "16px 20px"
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
  barra-superior:
    backgroundColor: "{colors.superficie}"
    height: "64px"
    padding: "0 32px"
---

# Design System: Conciliación de tarjetas

Registro del sistema de diseño **existente** del panel (tokens `--conc-*` del UX-02, AP-418, tal como está en `main` `78a8876b`). No propone un mundo visual nuevo. Los tokens viven en `angular-workspace/projects/panel/src/estilos/tokens/` y el tema de Angular Material en `angular-workspace/projects/panel/src/estilos/_tema.scss`. Si este archivo y el código no coinciden, manda el código y este archivo se actualiza.

## Overview

**Creative North Star: "El tablero de control"**

El panel es un tablero de control para cerrar cortes. Cada pantalla dice qué falta, en qué etapa está el corte y qué sigue, y pone por delante los estados, las etapas y los avisos que piden una decisión. El tono es **sobrio y preciso**: plano, denso y calmado. La confianza sale de la exactitud de las cifras, no del adorno.

El color tiene dos trabajos y ninguno más. El Azul VERIS identifica el producto en el menú lateral y marca la acción principal y la etapa en curso. Los cinco colores de estado (éxito, advertencia, peligro, información y neutro) dicen cómo está cada cosa, siempre acompañados de icono y texto. Todo lo demás son superficies blancas con borde fino sobre Papel gris, y texto en Tinta marina.

La densidad es la de una herramienta de trabajo diario: controles y filas de 40 px, tablas que se desplazan dentro de su caja y nunca la página, y cifras con dígitos tabulares alineadas a la derecha. La identidad es provisional (UXD-14): el logotipo público de VERIS en PNG y su azul, hasta que VERIS entregue su guía de marca (Q-61).

**Key Characteristics:**
- Plano por defecto: borde de 1 px para separar, sombra solo para lo que queda encima.
- Un menú lateral en Azul VERIS y un contenido blanco sobre Papel gris.
- Cinco papeles de estado, cada uno con texto oscuro sobre su contenedor claro.
- Letra del sistema, sin fuentes de Internet, en seis pasos.
- Cifras tabulares, alineadas a la derecha, con su veredicto a la vista.
- WCAG 2.2 AA: contraste comprobado por token y foco visible de 2 px.

## Colors

Una paleta de oficina: un azul de marca, una tinta marina para el texto, grises fríos para las superficies y cinco papeles de estado con contraste comprobado.

### Primary
- **Azul VERIS** (#276cf0): el fondo del menú lateral, el botón principal relleno, la etapa en curso, el foco visible y los medidores. Sobre blanco da 4,7:1. Nunca va como texto sobre Papel gris (4,3:1).
- **Azul VERIS intenso** (#1f5bd1): enlaces, botones de texto, la etiqueta de un campo con el foco, el detalle de la etapa en curso y el elemento del menú bajo el cursor. Supera 4,8:1 sobre todos los fondos del panel (UXQ-01, AP-431).
- **Azul VERIS suave** (#e6eefd): la fila o el elemento elegido y el fondo del avatar.
- **Azul VERIS tenue** (#f2f8fe) y **Borde de zona** (#b3d4f0): la zona para soltar archivos y la opción elegida, y el fondo de la etapa en curso.
- **Azul llave** (#d6e8f8): resalta las llaves de cruce.

### Neutral
- **Tinta marina** (#05243f): el texto principal, los avisos breves y el texto del elemento activo del menú. Da 15,8:1 sobre blanco. Es también el tono de la sombra y del velo.
- **Texto secundario** (#5a6576): etiquetas, ayudas, encabezados de tabla y detalles.
- **Papel gris** (#f5f6f8): el fondo de la página, solo detrás del contenido.
- **Superficie** (#ffffff): secciones, tarjetas, tablas, diálogos, menús y la barra superior.
- **Borde** (#e3e6eb), **Borde de control** (#d5dae1) y **Separador** (#edf0f3): el contorno de las secciones, el de los controles y la línea entre filas.
- **Cabecera de tabla** (#f8f9fb), **Fila bajo el cursor** (#fafbfc) y **Esqueleto** (#eef0f3): el encabezado fijo de las tablas, la fila bajo el cursor y las líneas de carga.

### Estados
- **Éxito** (#166534 sobre #dcfce7), **Advertencia** (#92400e sobre #fef3c7), **Peligro** (#991b1b sobre #fee2e2), **Información** (#1e40af sobre #dbeafe) y **Neutro** (#475569 sobre #eef1f5). Cada texto sobre su contenedor da entre 6,4:1 y 7,2:1. **Peligro suave** (#fef2f2) es un fondo de peligro aún más leve.
- **Barras** (#16a34a, #b45309, #dc2626, #0284c7 y #64748b): la versión saturada de cada estado para el borde de acento de las alertas, el filete de las tarjetas de cifra y los medidores. Llegan a 3:1 sobre blanco.

### Named Rules
**The Solo Tokens Rule.** Ninguna pantalla usa un color suelto. Si hace falta uno nuevo, se añade a `angular-workspace/projects/panel/src/estilos/tokens/_color.scss` con su contraste comprobado. `npm run estilos` (`angular-workspace/herramientas/comprobar-estilos.mjs`) rechaza los colores sueltos y comprueba el contraste de los pares de tokens y que el tema use los mismos colores.

**The Barra No Es Texto Rule.** Los colores de barra son para bordes, filetes y medidores, nunca para texto. El texto de estado usa el tono oscuro de su papel.

**The Azul Sobre Blanco Rule.** El Azul VERIS solo va como texto o icono sobre blanco. Sobre Papel gris, la fila elegida o una alerta, se usa el Azul VERIS intenso.

## Typography

**Display Font:** la letra del sistema (`system-ui`, con 'Segoe UI', Roboto, 'Helvetica Neue' y Arial de respaldo)
**Body Font:** la misma
**Label/Mono Font:** `ui-monospace` (con 'Cascadia Mono', 'SFMono-Regular' y Consolas) para importes, lotes, vouchers, autorizaciones, documentos y huellas

**Character:** una sola familia, la del sistema operativo, sin fuentes de Internet (DEC-062). La jerarquía sale del tamaño y del peso, no del cambio de familia. La monoespaciada se reserva para los datos que la analista compara carácter por carácter.

### Hierarchy
- **Título** (700, 1.75rem/2.25rem, −0.01em): uno solo por pantalla, el `h1`. Es también el tamaño del valor de las tarjetas de cifra.
- **Título de diálogo** (600, 1.25rem/1.75rem): diálogos y, en 700, las cifras de la ecuación de control.
- **Subtítulo** (600, 1rem/1.5rem): el título de cada sección y el veredicto «cuadra» o «no cuadra».
- **Cuerpo** (400, 0.875rem/1.25rem): todo el texto de trabajo, las celdas y los campos.
- **Ayuda** (400, 0.8125rem/1.125rem): etiquetas de datos, detalles bajo una cifra y títulos de tabla.
- **Leyenda** (400, 0.75rem/1rem; 600 en encabezados de tabla y etiquetas de estado): el mínimo del panel es 12 px.
- **Importe** (monoespaciada, 0.8125rem, dígitos tabulares): importes y códigos en las tablas.

### Named Rules
**The Cifras Tabulares Rule.** Toda cifra lleva dígitos tabulares (`font-variant-numeric: tabular-nums`) y, en una tabla, va alineada a la derecha y sin partirse (`.numero`).

**The Un Solo Título Rule.** Cada pantalla tiene un único título de 1.75rem. Las secciones bajan a subtítulo.

## Layout

- **Estructura:** un menú lateral fijo de 232 px y, a su derecha, una barra superior fija de 64 px con el contenido debajo. Lo que se desplaza es el contenido, y el foco nunca queda bajo la barra (2.4.11).
- **Anchos máximos del contenido:** 1240 px por defecto, 1320 px con panel lateral, 1600 px para tablas de datos y 960 px para lectura.
- **Márgenes de la página:** el contenido lleva 24 px arriba, 32 px a los lados y 48 px abajo desde 720 px. Por debajo de 720 px son 16 px, con 32 px abajo, y la barra superior pasa a 12 px de relleno.
- **Puntos de corte** (UXD-15): `medio` en 720 px, `amplio` en 1024 px y `escritorio` en 1280 px, en SCSS (`pc.desde`, `pc.hasta`) y en `angular-workspace/projects/panel/src/app/shared/medidas/medidas.ts`. Por debajo de 720 px el menú se oculta tras un botón y los pares nombre–dato pasan a una sola columna.
- **Ritmo:** escala de 4 px (4, 8, 12, 16, 20, 24, 32 y 40). Las secciones llevan 20 × 24 px de relleno y 24 px entre ellas. Los espacios van en px para que el diseño se mantenga cuando la persona agranda la letra.
- **Composiciones:** rejillas de tarjetas de cifra que se ajustan solas (mínimo 13rem). Lista con panel lateral de 320 a 420 px desde 1280 px; por debajo, el panel se abre encima. Tabla con su detalle al lado desde 1280 px y debajo en pantallas más estrechas.
- **Tablas:** una tabla que no cabe se desplaza dentro de su caja y la página nunca se desplaza a lo ancho. Las tablas largas fijan su encabezado dentro de la caja.

## Elevation & Depth

El panel es plano y la regla es firme. Las superficies se separan con un borde de 1 px y con el contraste entre Superficie y Papel gris, no con sombras. La sombra solo dice que algo queda encima del contenido: el panel lateral que se abre sobre la lista y la barra de acciones fija al pie. Los diálogos usan el velo de Tinta marina al 32 %.

### Shadow Vocabulary
- **Sombra fija** (`box-shadow: 0 -2px 8px rgb(5 36 63 / 8%)`): la barra de selección o de acciones fija al pie de una lista.
- **Sombra de panel** (`box-shadow: -8px 0 24px rgb(5 36 63 / 16%)`): el panel lateral que se abre encima en pantallas estrechas.

### Named Rules
**The Plano Por Defecto Rule.** Ninguna sección, tarjeta ni tabla lleva sombra en reposo. Si algo necesita destacarse, se usa un borde de acento de 3 px en el color de su estado, no una sombra.

## Shapes

Esquinas suavemente redondeadas en cuatro radios: 4 px para lo pequeño, 8 px para controles, botones, menús y alertas, 12 px para secciones, tarjetas y diálogos, y píldora para las etiquetas de estado y el avatar. Los bordes son de 1 px. Los acentos de estado son de 3 px: a la izquierda en las alertas, arriba en las tarjetas de cifra y abajo, por dentro, en la etapa en curso. Los marcadores de etapa y el avatar son círculos.

## Components

Firmes y contenidos: controles de 40 px con radio de 8 px y una sola acción destacada por pantalla. Nada llama la atención sin motivo. Los componentes de Angular Material se ajustan solo con sus variables y sus `*-overrides()` en el tema, nunca con CSS sobre sus clases internas.

### Buttons
- **Shape:** radio de 8 px, 40 px de alto y etiqueta en seminegrita (600).
- **Primary:** relleno en Azul VERIS con texto blanco. Uno por pantalla: es la acción principal de la tarea.
- **Secondary:** blanco, con borde de control (#d5dae1) y texto en Tinta marina.
- **Text:** sin fondo, con texto en Azul VERIS intenso. Para acciones de fila y acciones menores; no se parte en dos líneas dentro de una tabla.
- **Peligro:** relleno en Peligro (#991b1b, 8,3:1 con el blanco). Solo como botón final de un diálogo que descarta, rechaza o anula; en la pantalla, la acción abre el diálogo.
- **Hover / Focus:** los estados de Material. Foco con contorno de 2 px en Azul VERIS separado 2 px (en blanco dentro del menú). Un botón deshabilitado siempre dice por qué con texto asociado.

### Chips
- **Etiqueta de estado:** píldora de 24 px de alto con icono y texto en 12 px y seminegrita, en el texto oscuro de su papel sobre su contenedor. Los estados salen de un catálogo único; ninguno se muestra solo con color.
- **Chips de filtro:** muestran los filtros aplicados a una lista y se quitan uno a uno.

### Cards / Containers
- **Sección:** Superficie blanca, borde de 1 px, radio de 12 px, relleno de 20 × 24 px y sin sombra. Una tabla dentro de la sección llega hasta sus bordes.
- **Tarjeta de cifra:** etiqueta en texto secundario, valor de 1.75rem en negrita con dígitos tabulares y un detalle debajo. Si pide atención, lleva un filete superior de 3 px y una píldora con el motivo en advertencia o peligro. Si está resuelta, un visto en Éxito.
- **Alerta:** borde de acento de 3 px a la izquierda, radio de 8 px, texto oscuro del estado sobre su contenedor, título en seminegrita, acción opcional y botón de cerrar. Variantes de línea (compacta) y de franja (a todo el ancho, sin icono).

### Inputs / Fields
- **Style:** el campo con contorno de Material, de 40 px de alto y con texto de 0.875rem. En los filtros los campos van compactos, de 12rem, en fila y con sus botones al final.
- **Focus:** la etiqueta pasa al Azul VERIS intenso. Error en el rojo de error del tema (#d7263d).

### Navigation
- **Menú lateral:** fondo en Azul VERIS. El logotipo va sobre una placa blanca de radio 8 px para conservar sus colores. Los grupos llevan títulos en mayúsculas de 12 px con 0.08em de espaciado. Cada elemento mide 40 px, con radio de 8 px y texto blanco en 500. Bajo el cursor pasa al Azul VERIS intenso; el activo es blanco con texto en Tinta marina y en 600.
- **Barra superior:** blanca, de 64 px y fija, con borde inferior, migas de pan y avatar con las iniciales.
- **Estrecho:** por debajo de 720 px, el menú se abre con un botón y las migas se acortan.

### Pasos del corte
La franja de las cuatro etapas del corte (preparar, decidir con el banco, conciliar con las cuentas por cobrar y cerrar). Cada paso tiene un marcador circular de 28 px: neutro si está pendiente, en Éxito si está hecho y en Azul VERIS si está en curso. El paso en curso lleva fondo Azul VERIS tenue y un filete inferior de 3 px. Los pasos se ponen en fila cuando caben (contenedor de 46rem o más) y uno bajo otro cuando no.

### Ecuación de control
La sección que demuestra que el corte cuadra: el veredicto arriba («cuadra», en Éxito, o «no cuadra», en Peligro), con icono, y las cifras de la ecuación en una rejilla. Las cifras van en 1.25rem negrita, con dígitos tabulares, y la diferencia se destaca en Peligro cuando existe. Se muestra siempre, también cuando cuadra.

### Tabla
Encabezado fijo en Cabecera de tabla con texto secundario de 12 px en seminegrita. Filas de unos 40 px separadas por una línea, con fondo de Fila bajo el cursor. Importes a la derecha y en monoespaciada. La fila elegida va en Azul VERIS suave. El pie, en seminegrita, lleva una línea encima.

## Do's and Don'ts

### Do:
- **Do** usar solo los tokens `--conc-*` para color, tipo, radio, espacio y medidas, con `var()` desde cada componente.
- **Do** acompañar cada estado de icono y texto, con el color de su papel (texto oscuro sobre contenedor claro).
- **Do** mostrar una sola acción principal rellena por pantalla y explicar con texto por qué está deshabilitada una acción.
- **Do** alinear los importes a la derecha con dígitos tabulares, y mostrar la ecuación de control también cuando cuadra.
- **Do** separar las superficies con un borde de 1 px sobre Papel gris y reservar la sombra para lo que queda encima.
- **Do** mantener el foco visible de 2 px en Azul VERIS, separado 2 px, y respetar `prefers-reduced-motion` (las duraciones de 120 ms y 200 ms pasan a 0).
- **Do** ajustar Angular Material solo con sus variables y sus `*-overrides()` en el tema.

### Don't:
- **Don't** escribir colores, tamaños ni radios sueltos en un componente.
- **Don't** usar el Azul VERIS como texto sobre Papel gris, sobre la fila elegida ni sobre una alerta: ahí va el Azul VERIS intenso.
- **Don't** usar los colores de barra para texto.
- **Don't** cargar fuentes ni iconos de Internet: la letra es la del sistema y los iconos son SVG propios (`conc-icono`).
- **Don't** poner sombra a secciones, tarjetas o tablas en reposo.
- **Don't** dejar que la página se desplace a lo ancho: la tabla se desplaza dentro de su caja.
- **Don't** usar el botón de peligro fuera del diálogo final de una acción que descarta, rechaza o anula.
- **Don't** crear una identidad visual propia mientras VERIS no entregue su guía (UXD-14, Q-61).
