# Estándar visual del panel

Referencia de la skill `implementacion-frontend` para el rediseño tipo dashboard aplicado al panel en AP-310 y AP-313. Las fuentes son `docs/estandar-ui/plan-rediseno.md` (tokens en §3, límites del contrato en §4, decisiones D1–D10 en §8) y el prototipo de `docs/estandar-ui/prototipo-rediseno/`. Si este documento y el código de `main` no coinciden, manda el código, y se corrige este documento.

## 1. El prototipo

Cada `.dc.html` es una pantalla. Se lee como especificación de colores, espaciados, jerarquía, textos y estados; no es código de producción.

| Archivo | Pantalla | Ruta |
| --- | --- | --- |
| `Acceso.dc.html` | Acceso | `/acceso` |
| `Main.dc.html` | Resumen | `/dashboard` |
| `Carga.dc.html` | Carga de archivos | `/carga` |
| `Archivos.dc.html` | Archivos recibidos | `/ingesta` |
| `Cortes.dc.html` | Cortes y corridas | `/corridas` |
| `Corte.dc.html` | Detalle del corte | `/cortes/:corteId` |
| `EstadoCuenta.dc.html` | Estado de cuenta | `/cortes/:corteId/estado-cuenta` |
| `Errores.dc.html` | Errores | `/errores/:corteId` |
| `Cruces.dc.html` | Cruces por confirmar | `/cortes/:corteId/cruces-propuestos` |
| `Voucher.dc.html` | Detalle del voucher | `/cortes/:corteId/vouchers/:transaccionId` |
| `Sobrantes.dc.html` | Sobrantes | `/sobrantes` |
| `ExportacionErp.dc.html` | Archivo para el ERP | `/exportacion/:corteId` |
| `Exportables.dc.html` | Exportables | `/cortes/:corteId/exportables` |
| `Historico.dc.html` | Histórico | `/historico` |
| `Auditoria.dc.html` | Auditoría | `/auditoria` |
| `Reglas.dc.html` | Reglas por liquidador | `/bank-packs` |

- **Del prototipo se toma la composición**: el orden, la jerarquía, los espaciados, los textos de las acciones y los estados.
- **No se toman los datos.** Son inventados, y algunas cifras solo ilustran lo que el contrato aún no trae.
- **Lo que el contrato no trae se omite**, sin calcularlo en el panel para suplirlo (plan §4):
  - las tarjetas de cifra del tablero (C2, D4);
  - los importes por resultado del estado de cuenta (C4);
  - los conteos de los chips (C6);
  - las insignias del menú (C7);
  - el buscador, la campana y «Descargar resumen» (C12);
  - «N de M condiciones listas» (C13, D6).
- **La voz del panel es de usted**, aunque el prototipo tutee.
- **El aviso de datos sintéticos** (`conc-aviso-provisional`, DEC-059) se mantiene, aunque el prototipo no lo tenga.

## 2. Tokens y tema

- **Colores y medidas**: solo los tokens `--conc-*` de `styles.scss`. Un color nuevo se añade allí, con su contraste calculado (plan §3.3), nunca en el componente.
  - Marca: `--conc-marca`, `-intenso`, `-oscuro`, `-suave`, `-tenue`; además `--conc-llave` y `--conc-borde-zona`.
  - Texto y superficies: `--conc-texto`, `--conc-texto-secundario`, `--conc-fondo`, `--conc-superficie`, `--conc-borde`, `--conc-borde-control`, `--conc-separador`, `--conc-cabecera-tabla`, `--conc-fila-hover`.
  - Estados, en pares de texto y contenedor: `--conc-exito`, `--conc-advertencia`, `--conc-peligro`, `--conc-informacion` y `--conc-neutro`, cada uno con su `-contenedor`.
  - Barras: `--conc-barra-*`. Las ámbar y celeste son las oscurecidas de D3.
  - Medidas: `--conc-radio-tarjeta` (12 px), `--conc-radio-control` (8 px), `--conc-ancho-pagina` (1240 px), `--conc-ancho-pagina-con-panel` (1320 px), `--conc-alto-barra`, `--conc-ancho-menu`, `--conc-mono`.
- **Dos reglas de contraste**:
  - El azul de marca nunca va como texto sobre el fondo gris.
  - Sobre `--conc-marca-suave` (fila elegida, chip activo), el texto va en `--conc-marca-intenso`.
- **Material se ajusta en el tema de `styles.scss`, no por componente**:
  - botones de 40 px, radio 8 y etiqueta de peso 600; el secundario (`mat-stroked-button`) blanco, con borde gris y texto azul marino;
  - campos de 40 px con texto de 14 px;
  - el selector con texto de 14 px.
- **Tipografía**: la del sistema. Título de pantalla de 28 px en negrita (D7); las cifras con `font-variant-numeric: tabular-nums` (clases `.importe`, `.numero`, `.mono`).

## 3. Marco

- **Menú**: `MENU` de `core/marco/navegacion.ts`, con los grupos y el orden del prototipo.
  - `roles` solo esconde; mandan las guardas y el servidor.
  - Una pantalla de un corte lleva `delCorte` y `activaEn`. Va al corte abierto o al último que se abrió (`CorteReciente`, en `sessionStorage`); si no hay ninguno, a «Cortes y corridas».
- **`data` de la ruta**:
  - `modulo` es la miga;
  - `conPanel` usa el ancho de 1320 px;
  - `pantallaCompleta` quita la caja del contenido y las migas. Solo la usa el acceso.
- **Logotipo**: el de la constante `LOGOTIPO`, provisional hasta el SVG oficial (D1, Q-61).

## 4. Composición

- **Encabezado**: `conc-encabezado`, con un solo `h1`, y sus zonas `[conc-estados]`, `[conc-contexto]` y `[conc-acciones]`.
  - Una acción principal (`mat-flat-button`), como mucho dos secundarias (`mat-stroked-button`) y el resto en «Más acciones» (`mat-icon-button` con `mat-menu`).
  - Una acción que no se puede usar dice por qué, en texto enlazado con `aria-describedby` (como en `features/corte`).
- **Secciones**: cada bloque es una `.seccion` (tarjeta blanca con borde, radio 12 y relleno de 20 y 24 px), con su `.titulo-seccion`.
- **Dos columnas**: una sola columna por defecto. Desde unos 1024–1100 px:
  - `minmax(0, 2fr) minmax(18rem, 1fr)`, como el voucher;
  - o `minmax(0, 3fr) minmax(18rem, 2fr)`, como el corte.

  Todo hijo de una rejilla lleva `min-width: 0`.
- **Cifras**: el texto del backend con los pipes `importe`, `fecha`, `fechaHora` y `porcentaje` (D5): `USD -2.234,87` y `26,32 %`. Una cifra destacada va en `conc-tarjeta-de-cifra`, solo si el contrato la trae.
- **Tablas**:
  - `.tabla` dentro de `.caja-tabla`: si no cabe, se desplaza dentro de su caja y la página nunca se desplaza a lo ancho. Dentro de una `.seccion`, la caja llega a los bordes.
  - Filas de 40 px (D8).
  - Las acciones de la fila van con `conc-acciones-de-fila`.
- **Filtros**:
  - `conc-chips-de-filtro`, con `variante="chips"` o `variante="pestanas"`. La pantalla guarda el filtro con su propia lógica.
  - Los campos compactos llevan `appearance="outline" subscriptSizing="dynamic"` en cada campo. **No** se usa `MAT_FORM_FIELD_DEFAULT_OPTIONS` global: añade unos 106 kB al paquete inicial.
- **Estados**: `conc-estado`, con `dominio` y `codigo` del `catalogo-de-estados.ts`. Llevan icono y texto: el color nunca es la única señal (RNF-070).
- **Comparación vale–ERP** (cruces, voucher):
  - una fila por dato, con la columna «Resultado» tomada de `noCoinciden` del backend;
  - por debajo de 720 px, el texto del resultado queda solo para el lector de pantalla.

### Piezas de `shared/`

| Pieza | Para qué |
| --- | --- |
| `conc-encabezado` | Encabezado de la pantalla, con sus zonas |
| `conc-estado` | Etiqueta de estado del catálogo |
| `conc-tarjeta-de-cifra` | Cifra destacada del backend; la variante que pide acción lleva el motivo en texto |
| `conc-barra-de-composicion` | Barra apilada con su leyenda en tabla; las cifras son del backend |
| `conc-chips-de-filtro` | Filtro de una sola elección, en chips o pestañas |
| `conc-pasos` | Franja de etapas de un proceso, con `aria-current="step"` |
| `conc-lista-de-tareas` | «Qué requiere acción», en el orden del servidor |
| `conc-panel-lateral` | Detalle junto a la lista, dentro de `.lista-con-panel`. Por debajo de 1280 px (`PANEL_ENCIMA`) se abre encima, como diálogo lateral |
| `conc-acciones-de-fila` | Hasta dos acciones; si hay más, un menú «Acciones» |
| `confirmar()` | Confirmación de una acción importante o irreversible (`shared/confirmacion`) |
| `conc-estado-vacio` | Mensaje y acción siguiente en lugar de una tabla en blanco |
| `conc-cargando` | La forma del contenido mientras carga |
| `conc-diagnostico` | Tarjeta de diagnóstico de un error, con «Reintentar» opcional |
| `conc-icono` | Icono SVG local (`NombreDeIcono`), siempre junto a un texto |
| `conc-aviso-provisional` | El aviso de datos sintéticos (DEC-059) |

## 5. Accesibilidad y pantalla estrecha

- **WCAG 2.2 AA**:
  - los contrastes de plan §3.3;
  - foco visible;
  - los botones de solo icono llevan `aria-label`;
  - el texto oculto a la vista usa `.solo-lector`.
- **A 400 px**:
  - la página no se desplaza a lo ancho (`scrollWidth ≤ 400`);
  - la caja de cada tarjeta queda dentro de la pantalla;
  - las tablas se desplazan dentro de su `.caja-tabla`.

## 6. Comprobación

- **Pruebas y construcción**: `npx ng lint`, `npx ng test --watch=false` y `npx ng build --configuration production`, sin aviso del presupuesto del paquete inicial.
- **De punta a punta**: `npx playwright test`.
  - Sirve en el puerto 4310 con `e2e/proxy.e2e.json`, sin backend, y responde con `conApiSintetica`; `sinRespuesta` debe quedar vacío.
  - Para usar un Chromium del sistema: `PLAYWRIGHT_CHROMIUM=<ruta>`.
  - Cada prueba nueva lleva su identificador de caso (DEC-035).
- **A 400 px**: `page.setViewportSize({ width: 400, height: 800 })`, comprobando `scrollWidth` y la caja de cada tarjeta.
- **Capturas**: `CAPTURAS=<carpeta fuera del repositorio> npx playwright test capturas [--grep <pantalla>]`, a 1440 y 400 px. Se comparan lado a lado con la misma pantalla del prototipo y no se suben al repositorio.
- **Informe**: qué se aplicó del prototipo y qué se dejó fuera por el contrato, con su referencia de plan §4.
