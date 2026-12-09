# Plan técnico del rediseño tipo dashboard del panel

| Campo | Contenido |
|---|---|
| Documento | Plan técnico del rediseño del panel |
| Prompt de origen | PROMPT 22 (implementación incremental) |
| Versión | 0.1 |
| Estado | **APROBADO por el líder técnico el 09-dic-2026 (AP-310)**, con las recomendaciones de §8. Preparado con AP-309 |
| Fecha | 09-dic-2026 |
| Clasificación | C2 |
| Carpeta | `docs/estandar-ui/`, con la referencia visual en `prototipo-rediseno/` (16 pantallas `.dc.html`, `LEEME.md`, `canvas.json` y `logo-veris.png`) |
| Incidencia | `VCTDC-<n>`: **sin número todavía**; las ramas llevan `VCTDC-PEND` |

> El prototipo es especificación, no código: se reproducen sus colores, espaciados, jerarquía, textos y estados con Angular Material 3 y las piezas de `shared/`. Lo que el contrato no trae **no se muestra**: el panel no suma, no resta, no calcula porcentajes ni cuenta cifras derivadas.

---

## 1. Fuentes revisadas

| Fuente | Qué se tomó |
|---|---|
| `prototipo-rediseno/*.dc.html` y `LEEME.md` | Las 16 pantallas: estilos de su bloque `<style>`, estructura, textos y datos de ejemplo |
| `conciliacion-tarjetas/CLAUDE.md`, `angular-workspace/CLAUDE.md` y `.claude/rules/` del repositorio | Reglas del panel: no recalcular, prefijo `conc`, dependencias, Playwright para las pruebas de punta a punta |
| `panel/src/app/core/api/contrato.ts` | Los tipos que el panel recibe hoy, para contrastar cada cifra del prototipo (§4) |
| `features/`, `shared/`, `core/marco/` y `styles.scss` | Lo que existe hoy y se reutiliza |
| `docs/03-requirements/UI_DESIGN_GUIDELINES.md` 0.3 (APROBADO, AP-014) | **El estándar visual vigente.** El encargo cita `docs/estandar-ui/` del repositorio como estándar actual, pero esa carpeta no existe; el estándar es esta guía |
| `docs/03-requirements/SCREEN_SPECIFICATIONS.md` 0.10 (APROBADO, AP-014) | La composición aprobada de cada pantalla |
| DEC-062 | Angular Material y CDK; tema estándar ajustado por variables; sin fuentes ni iconos de Internet |
| `docs/03-requirements/SCREEN_GAP_INVENTORY.md` 0.1 (PROPUESTA) | Brechas funcionales que el rediseño no cierra |

El prototipo usa solo datos inventados (liquidadores A a E, una usuaria ficticia, cifras sintéticas). El único nombre real es el texto alternativo del logotipo.

---

## 2. Lo que hay que resolver antes de implementar

### 2.1 Condiciones del encargo que faltan

| # | Qué | Efecto |
|---|---|---|
| F1 | La incidencia sigue como `VCTDC-<n>` | Sin número no hay rama `feature/VCTDC-<n>-…` ni pie `Refs:`. Bloquea las fases, no este plan |
| F2 | La carpeta del prototipo está en `docs/estandar-ui/` del **espacio de trabajo**, no en el repositorio | El plan se escribió aquí, junto a ella. Copiarla al repositorio va en la fase 0, con la decisión D10 |

### 2.2 Choques con documentos aprobados

El rediseño cambia decisiones que hoy están aprobadas. Ninguna se aplica sin la decisión correspondiente de §8 y la actualización del documento (§9).

| Documento y sección | Hoy dice | El encargo pide | Decisión |
|---|---|---|---|
| Guía §1, logotipo | «El logotipo no se usa» (AP-240) | El logo en el menú lateral | D1 |
| Guía §2, valores | Fondo `#F3F4F5`, bordes `#D0D5DD`, peligro `#D7263D`, éxito `#1B5E20`, advertencia `#6D4C00` | Fondo `#F5F6F8`, borde `#E3E6EB` y cinco pares de estado nuevos | D2 |
| Guía §3, tipografía | Título de pantalla 24, de sección 20; la negrita solo para totales y la ecuación de control | h1 28/36 en 700, h2 16/24 en 600, cifra de tarjeta 28/36 en 700 | D7 |
| Guía §4, densidad | Filas de unos 36 px; tablas sin ancho máximo | Celdas con 12 px de relleno (filas de unos 44 px); página de 1240 o 1320 px como máximo | D8 |
| Guía §5, tarjetas | «Encabezado con el liquidador y el semáforo; cuerpo con 3 a 5 datos; una acción» | El tablero pasa a una tabla «Salud del cruce por liquidador» | D4 |
| SCR-002 | «Una tarjeta por liquidador con el estado del corte vigente» | La misma tabla, más tarjetas de cifra de la semana | D4 |
| SCR-001 | Acceso con el correo, solo en el entorno local, hasta la autenticación real (DEC-020, Q-21) | Formulario con correo y **contraseña** | No se implementa la contraseña (§4, C11) |
| Guía §5, importes | «Los negativos con signo»; el panel muestra `USD -2.234,87` | `−USD 2.234,87` y `+USD 0,01` | D5 |
| Ninguna (no está fijado) | El porcentaje sale como llega: `26.32 %` | `26,32 %` | D5 |

DEC-062 se mantiene: Material y CDK, tema ajustado por variables y sin recursos de Internet. Inter y JetBrains Mono, que el prototipo carga de Google Fonts, **no** entran: van `system-ui` y la monoespaciada del sistema, como hoy.

---

## 3. Lenguaje visual: tokens y contraste

### 3.1 Dónde viven

- Todo en `styles.scss`, como variables `--conc-*` o dentro de `mat.theme-overrides`. Ningún color suelto en los componentes.
- La paleta generada (`_theme-colors.scss`) no se toca.
- **Forma y alto de los botones** (radio 8 px, alto 40 px): con las funciones `*-overrides` de Material para el botón, no con CSS que pise sus clases internas.
- **El fondo gris** va en `body` y en el contenedor del marco. Las superficies de Material (tarjetas, diálogos, menús y tablas) siguen en blanco (`surface`).

### 3.2 Tokens propuestos

| Token | Valor | Sustituye a |
|---|---|---|
| `--conc-marca`, `--conc-marca-intenso`, `--conc-marca-suave` | `#276CF0`, `#1F5BD1`, `#E6EEFD` | Los mismos |
| `--conc-texto` | `#05243F` | `on-surface` (el mismo valor) |
| `--conc-texto-secundario` | `#5A6576` | Nuevo |
| `--conc-fondo` | `#F5F6F8` | `background: #ffffff` |
| `--conc-borde`, `--conc-separador`, `--conc-cabecera-tabla`, `--conc-fila-hover` | `#E3E6EB`, `#EDF0F3`, `#F8F9FB`, `#FAFBFC` | `outline-variant` en tarjetas y tablas |
| `--conc-exito` / `-contenedor` | `#166534` / `#DCFCE7` | `#1B5E20` / `#DCEDC8` |
| `--conc-advertencia` / `-contenedor` | `#92400E` / `#FEF3C7` | `#6D4C00` / `#FFECB3` |
| `--conc-peligro` / `-contenedor` | `#991B1B` / `#FEE2E2` | Nuevo; `error: #D7263D` se mantiene para los errores de los campos de Material |
| `--conc-informacion` / `-contenedor` | `#1E40AF` / `#DBEAFE` | Nuevo |
| `--conc-neutro` / `-contenedor` | `#475569` / `#EEF1F5` | Nuevo |
| `--conc-barra-*` | Rojo `#DC2626`, ámbar `#B45309`, verde `#16A34A`, celeste `#0284C7`, gris `#64748B` | Nuevo. **Ámbar y celeste, más oscuros que en el encargo** (D3) |
| `--conc-radio-tarjeta`, `--conc-radio-control` | 12 px, 8 px | Nuevo |

### 3.3 Contraste (WCAG 2.2 AA), calculado par por par

| Par | Contraste | Resultado |
|---|---|---|
| Texto `#05243F` sobre blanco · sobre `#F5F6F8` | 15,78 · 14,60 | Cumple |
| Secundario `#5A6576` sobre blanco · `#F5F6F8` · `#F8F9FB` | 5,90 · 5,46 · 5,60 | Cumple |
| Marca `#276CF0` sobre blanco | 4,68 | Cumple (justo) |
| **Marca `#276CF0` sobre `#F5F6F8`** | **4,33** | **No cumple**: el azul nunca va como texto sobre el fondo gris, solo sobre blanco |
| **Marca `#276CF0` sobre `#E6EEFD`** | **4,01** | **No cumple**: sobre el azul suave (fila elegida, chip activo, botón de texto al pasar el cursor) el texto va en `#1F5BD1`, que da 5,18 |
| Llave `#1F5BD1` sobre `#D6E8F8` | 4,82 | Cumple |
| Blanco sobre `#276CF0` (menú) · sobre `#1F5BD1` (hover) | 4,68 · 6,04 | Cumple |
| Los cinco pares de estado | De 6,37 a 7,15 | Cumplen |
| Botón destructivo, blanco sobre `#991B1B` | 8,31 | Cumple |
| Anillo de foco `#276CF0` sobre blanco · sobre `#F5F6F8`; blanco sobre el menú | 4,68 · 4,33 · 4,68 | Cumplen 3:1 |
| **Barras ámbar `#F59E0B` · celeste `#0EA5E9`** sobre blanco | **2,15 · 2,77** | **No cumplen 3:1** (1.4.11). Con `#B45309` y `#0284C7`: 5,02 y 4,10 |
| Borde de tarjeta `#E3E6EB` · de botón secundario `#D5DAE1` | 1,25 · 1,41 | Decorativos. El botón se identifica por su texto; **los campos de formulario conservan el contorno de Material**, que sí llega a 3:1 |

El color nunca es la única señal (RNF-070): todo estado lleva icono y texto, también el borde «pide acción» de las tarjetas de cifra.

---

## 4. Lo que el prototipo muestra y el contrato no trae

Se comprobó cada cifra contra `contrato.ts`. Las seis del encargo se confirman; además aparecen siete casos nuevos. Ninguna se calcula en el panel: el elemento se omite o se muestra sin el dato, y queda pendiente de una solicitud de cambio de `contrato/` (N2).

| Id | Qué falta | Elemento afectado | Qué hace el panel sin el dato |
|---|---|---|---|
| C1 | `TrabajoPendiente` trae `tipo`, `bancoId`, `corteId` y `cantidad`: sin `monto`, sin `prioridad` y sin desglose por motivo | Importe, orden por urgencia, icono de urgencia y «la mayoría sin registro contable» en «Qué requiere acción» | La lista en el orden del servidor, con el icono según el tipo de tarea y sin importe |
| C2 | Ningún total de la semana. `TarjetaDeBanco` trae conteos por liquidador (`errores`, `debiles`, `sobrantes`), pero ningún importe | Las cuatro tarjetas de cifra del tablero y «Dinero en riesgo por liquidador». «Conciliados con el banco 1 de 5» y «Registrados en el ERP 1 de 5» también son conteos derivados | **El tablero no lleva tarjetas de cifra** hasta C2 (D4) |
| C3 | El histórico del % de cruce por liquidador | Columna «Últimas 6 semanas» | Se omite la columna |
| C4 | `ResumenEstadoDeCuenta` trae conteos por resultado y los totales, sin importes por resultado | «Qué explica la diferencia» con importes | Los mismos renglones con su **conteo** |
| C5 | `ResumenDeErrores` trae `pendientes`, `resueltos` y, por motivo, `cantidad`, `monto` y `accionSugerida`; **no** trae el total pendiente | «USD 1.575,56 por aclarar» en el encabezado | Encabezado con «5 pendientes · 0 resueltos». Las tarjetas por motivo **sí** tienen su importe |
| C6 | Conteos por estado del estado **actual** de los vales del corte | Conteo en los chips de la lista de vouchers | Chips sin conteo. `Corrida.resultados` tiene conteos por categoría, pero son los de la corrida: al confirmar un cruce después, dejan de coincidir con la lista, así que no se usan en los chips |
| C7 | Totales de todos los liquidadores para el menú | Insignias «Errores 20» y «Cruces 4» del menú | Sin insignias |
| C8 | La suma de los créditos **elegidos** | «Suma de los elegidos» y «Diferencia con el valor a pagar» en «¿Cuál es el pago?» | El panel hoy no suma lo elegido, a propósito (R-10; `elegir-el-pago.ts:20`). Se muestran `creditos.suma` y `creditos.diferencia` del servidor como «de los créditos posibles», más la justificación si lo elegido no cubre el valor |
| C9 | El número de errores que se reprocesarían y la pista sobre la causa | «Reprocesar 4 pendientes» y «¿Dígitos invertidos al registrar en caja?» en errores | Botón «Reprocesar los pendientes», sin número; sin pista. «La más parecida en el ERP» **sí** existe (`RastroDeError.parecidas`, con `noCoinciden`) |
| C10 | El antes y el después de cada evento. El tipo los tiene (`antes`, `despues`), pero el backend no los guarda (inventario, SCR-017) | «Qué cambió» en el detalle de la auditoría | «Sin datos del cambio» cuando llegan vacíos |
| C11 | La autenticación real (DEC-020, Q-21) | Campo de contraseña en el acceso | Se conserva el acceso de prueba con el correo, solo en el entorno local |
| C12 | Búsqueda global, alertas (OPA-005, `Tablero.alertas: unknown[]`) y resumen descargable de la semana | Buscador y campana de la barra superior; «Descargar resumen» del tablero | Se omiten |
| C13 | El número de condiciones de cierre que se cumplen | «1 de 6 condiciones listas» en el corte | **El panel lo cuenta hoy** (`corte.ts:147`). La regla del encargo («ni conteos derivados») lo excluye: D6 |

**Sí vienen del contrato** y se implementan:
- **Corte:** las cuatro tarjetas (`resultados.totalRegistros`, `totalMonto`, `pctCruce`, `esperandoBanco` y `erroresAbiertos`, con sus `montos`), la composición con su diferencia contra lo declarado y la lista de cierre (`checklistCierre`).
- **Estado de cuenta:** el control del corte (`totales`), los chips por semáforo (`resumen.semaforo`), la fila de totales, los créditos de cada liquidación y los créditos sin liquidación.
- **Cruces:** las pestañas por estado, cuyo conteo es el `total` que devuelve el servidor para cada estado (una consulta por pestaña); la comparación y `noCoinciden`.
- **Voucher:** los cálculos con su tasa, regla y versión.
- **Archivo para el ERP:** las validaciones, el control y la vista previa.
- **Exportables y archivos:** `totalFilas` y `generadoPor` de los exportables; `cargadoPor`, `origen` y `totalMonto` de los archivos.
- **Cortes y corridas:** `insumosPorConciliar`.
- **Histórico:** `depuradoAt`.

**Fallos del propio prototipo** que no se copian:
- En la tabla de errores, la columna de importes se llama «Liquidador»; se llamará «Valor».
- El acceso promete «Toda acción contable pide confirmación» y «Cada cambio queda en la auditoría»; la segunda no es cierta del todo mientras falte C10.

---

## 5. Marco (`core/marco`)

| Elemento | Propuesta | Cambia respecto de hoy |
|---|---|---|
| Menú lateral | 232 px, fondo `--conc-marca`, textos blancos, grupos en mayúsculas de 11 px con espaciado 0,08em, enlace activo en blanco con texto `#05243F` y peso 600, icono de `conc-icono` en cada enlace | Hoy el menú es claro. Hacen falta iconos nuevos (cargar, archivos, cortes, banco, error, cruce, sobrante, ERP, exportable, histórico, auditoría, reglas), todos SVG locales |
| Logo | Placa blanca con radio de 10 px y el texto «Conciliación de tarjetas» debajo. La ruta de la imagen está en una constante del marco. El PNG va a `public/` como recurso local | Nuevo (D1). Falta la versión SVG oficial |
| Grupos | Inicio · Insumos · Conciliación · Salidas · Configuración | «Consulta y salidas» pasa a «Salidas»; el archivo para el ERP y los exportables se abren desde el corte (abajo) |
| Pantallas de un corte | Estado de cuenta, errores, cruces por confirmar, archivo para el ERP y exportables necesitan `corteId`, así que **no pueden ser enlaces fijos del menú** como en el prototipo. Propuesta: un grupo «Este corte» que aparece solo en las rutas con `corteId`, con esos cinco enlaces | Nuevo |
| Insignias | Ninguna (C7) | — |
| Barra superior | Blanca, 64 px: botón del menú (en pantalla estrecha), usuario con su rol y «Salir». Sin buscador ni campana (C12) | Hoy ya tiene usuario, rol y «Salir» |
| Migas | Como hoy. En las pantallas de un corte nombran el liquidador y las fechas | Sin cambio |
| Pantalla estrecha | Por debajo de 720 px el menú se oculta tras su botón y las tablas se desplazan dentro de su caja; la página nunca se desplaza a lo ancho | El punto de corte pasa de 60rem (960 px) a 720 px |
| Ancho del contenido | 1240 px; 1320 px en errores, archivos y auditoría, que llevan panel lateral. Relleno de 24 a 32 px | Hoy, 80rem (1280 px) para todas (D8) |

El selector de semana va en el encabezado del tablero (CAM-003), no en la barra superior como en el prototipo: solo el tablero lo usa.

---

## 6. Piezas de `shared/`

Todas son standalone, con `OnPush` y signals, y cada una lleva su `*.spec.ts`.

**Reglas comunes:**
- Ninguna pieza usa `core/api` ni `features`.
- Las cifras entran como texto ya formateado por las tuberías (`importe`, `fecha`) o como el `Dinero` del servidor; **ninguna pieza hace cuentas con importes**.

| Pieza | Entradas (`input`) | Salidas (`output`) | Notas |
|---|---|---|---|
| `conc-encabezado` | `titulo` (obligatorio), `contexto` y `sobretitulo` (opcionales) | — | Proyección de contenido en tres zonas: `[estados]` (etiquetas `conc-estado`), `[accion-principal]` y `[acciones-secundarias]` (dos como máximo). «Más acciones» reutiliza `conc-acciones-de-fila`. **Las migas siguen en el marco**: `shared` no puede depender de `core/marco` |
| `conc-tarjeta-de-cifra` | `etiqueta` y `cifra` (obligatorias), `detalle`, `enlace` (`{ texto, ruta }`), `pideAccion` (`'no' \| 'advertencia' \| 'peligro'`) y `motivo` | — | La variante «pide acción» pone un borde superior de 3 px **y** un icono con el texto de `motivo`. La cifra va en 28/36, en 700 y con `tabular-nums` |
| `conc-chips-de-filtro` | `etiqueta` (para `aria-label`), `opciones` (`{ valor, texto, conteo: number \| null }[]`) y `elegido` | `cambio` (el valor) | `aria-pressed` en cada chip; el conteo, solo si lo da el servidor. **No escribe la dirección**: la escribe la pantalla con su lógica, como hace hoy `lista-en-la-direccion.ts`, que es del corte |
| `conc-barra-de-composicion` | `titulo`, `segmentos` (`{ texto, conteo, monto: Dinero, tono }[]`) y `total` (`{ conteo, monto }` del servidor) | — | El ancho de cada segmento es `conteo / total.conteo`, un cálculo solo para dibujar: no se muestra ningún número calculado. La leyenda es una tabla con las cifras del servidor, que además es la alternativa textual. Sustituye a la tabla de `balance-de-la-corrida`; la ecuación de control se queda en el corte |
| `conc-panel-lateral` | `titulo` y `abierto` | `cerrar` | En pantalla ancha va junto a la lista. En pantalla estrecha se abre como diálogo lateral (`MatDialog`, con `BreakpointObserver`, como el marco). Atrapa el foco con `cdkTrapFocus`, cierra con Esc y devuelve el foco al elemento que lo abrió |
| `conc-lista-de-tareas` | `tareas` (`{ icono, titulo, contexto, importe: Dinero \| null, accion: { texto, ruta } }[]`) | — | Con el contrato de hoy, `importe` siempre llega vacío y el icono sale del tipo de tarea (C1) |
| `conc-pasos` | `pasos` (`{ titulo, detalle, estado: 'hecho' \| 'en-curso' \| 'pendiente' \| 'bloqueado', enlace }[]`) | — | Cada estado lleva un texto para el lector de pantalla («Lista:», «En curso:»), como en el prototipo |

**Piezas que se ajustan a los tokens nuevos sin cambiar su API:** `conc-estado` (los cinco pares de estado), `conc-icono` (iconos nuevos), `conc-diagnostico`, `conc-estado-vacio`, `conc-cargando`, `conc-confirmacion` y `conc-acciones-de-fila`.

---

## 7. Pantalla por pantalla

En todas se conservan la lógica, las guardas de rol, los diálogos de confirmación y los textos de diagnóstico: cambian la composición y el estilo. Todas usan `conc-encabezado` y ponen las tablas dentro de una tarjeta.

| Pantalla (prototipo → carpeta) | Qué cambia | Qué se reutiliza | Qué no se implementa |
|---|---|---|---|
| **Tablero** (`Main` → `tablero`) | Encabezado con el selector de semana; lista «Qué requiere acción» con `conc-lista-de-tareas`; tabla «Salud del cruce por liquidador» con semáforo, % de cruce con su barra, errores, cruces débiles y estado de cuenta | `TableroApi` con `semana`; el peor color del estado de cuenta (`tablero.ts:106`) | Las cuatro tarjetas de cifra y «Dinero en riesgo» (C2); «Últimas 6 semanas» (C3); importe y urgencia (C1); «Descargar resumen» (C12) |
| **Corte** (`Corte` → `corte`) | `conc-pasos` con las tres etapas y el cierre como cuarto paso; cuatro tarjetas de cifra; composición con `conc-barra-de-composicion`; «Para cerrar el corte» como lista con icono por condición; historial de corridas; vouchers con `conc-chips-de-filtro`. El botón de una etapa que no se puede usar dice por qué (`aria-describedby`) | Lógica de las etapas, `lista-en-la-direccion.ts`, avance de la corrida y sus variantes | Conteos en los chips (C6); «1 de 6» según D6 |
| **Estado de cuenta** (`EstadoCuenta` → `estado-cuenta`) | Bloque de control con valor a pagar, acreditado y diferencia; «¿Cuál es el pago?» como tarjeta por liquidación con varias acreditaciones, con sus créditos y los diálogos actuales; chips por semáforo; tabla con fila de totales y el interruptor de comisión y retenciones; créditos sin liquidación | Los diálogos DLG-24 a DLG-27, el libro de cuadre y el semáforo | Importes en «Qué explica la diferencia» (C4); suma de lo elegido (C8) |
| **Errores** (`Errores` → `errores`) | Tarjetas por motivo que sirven de filtro (`porMotivo`); lista con selección y barra de acciones; **el rastro pasa del diálogo a `conc-panel-lateral`** junto a la lista | Acciones (tomar, descartar, derivar, reprocesar), `rastro-del-error` como contenido del panel y la descarga | Total pendiente (C5); número del reproceso y la pista (C9) |
| **Cruces por confirmar** (`Cruces` → `cruces-propuestos`) | Una tarjeta por cruce con la comparación vale frente a cuenta por cobrar, las llaves marcadas y lo que no coincide resaltado; Confirmar, Elegir otra cuenta y Rechazar; pestañas por estado con el `total` del servidor | Confirmación en lote con su informe de fallos y el diálogo de candidatas | — |
| **Voucher** (`Voucher` → `voucher`) | Franja de datos del vale; comparación con la cuenta por cobrar; «Cómo llegó y cómo se concilia»; cálculos; historia | Todo `DetalleDeVoucher` (AP-306) | — |
| **Carga** (`Carga` → `carga`) | Formulario en tarjeta; «Cargas recientes» al lado; resultado validado, repetido o rechazado con `conc-diagnostico` | La carga y sus resultados | — |
| **Archivos recibidos** (`Archivos` → `ingesta`) | Lista con el detalle en `conc-panel-lateral` en lugar de otra vista | Filtros, filas observadas y anular | — |
| **Cortes y corridas** (`Cortes` → `corridas`) | Selector de liquidador como botones; avance de la preparación arriba; tabla de cortes; el botón deshabilitado dice por qué | `CorteDeBanco` y el avance | — |
| **Sobrantes** (`Sobrantes` → `sobrantes`) | Chips por estado, barra de selección y tabla en tarjeta | Derivar y devolver | — |
| **Archivo para el ERP** (`ExportacionErp` → `exportacion`) | «Generar un archivo nuevo», **«Antes de generar»** con las `validaciones` y las opciones; «Generar» deshabilitado con su motivo; vista previa con el control; archivos del corte con su ciclo de vida | El ciclo de exportación y los diálogos | — (la lectura para el auditor es del bloque 7 del inventario, no de este rediseño) |
| **Exportables, Histórico, Reglas** | Encabezado, filtros y tabla en tarjeta. Reglas: selector de liquidador como botones y la comparación de versiones | Todo | — |
| **Auditoría** (`Auditoria` → `auditoria`) | Filtros, tabla y el detalle del evento en `conc-panel-lateral`. Sigue sin ser visible para el analista | Todo | «Qué cambió», si llega vacío (C10) |
| **Acceso** (`Acceso` → `acceso`) | Presentación a la izquierda y el formulario a la derecha | El acceso de prueba | La contraseña (C11) |

---

## 8. Decisiones que pide el plan

| # | Decisión | Recomendación |
|---|---|---|
| D1 | Usar el logotipo en el menú, en contra de la guía §1 (AP-240) | **Sí**, con el PNG provisional y la ruta en una constante. Pedir el SVG oficial y anotarlo con Q-61 |
| D2 | El fondo gris y los tokens de §3.2, con los cinco pares de estado en lugar de `--conc-exito` y `--conc-advertencia` | **Sí**: todos cumplen AA con las dos reglas de §3.3 (el azul nunca sobre el gris ni sobre el azul suave) |
| D3 | Barras ámbar y celeste más oscuras (`#B45309`, `#0284C7`) que las del encargo | **Sí**: las del encargo no llegan a 3:1 |
| D4 | El tablero como tabla en lugar de tarjetas (SCR-002 y guía §5) y, mientras falte C2, sin tarjetas de cifra | **Sí a la tabla.** Las tarjetas de cifra, cuando el contrato traiga los totales |
| D5 | Formato de negativos y porcentajes | Negativos como hoy, `USD -2.234,87`, sin `+` en los positivos, como dice la guía §5. Porcentajes con coma, `26,32 %`: un formateador que solo cambia el separador del texto del servidor, sin convertirlo a número |
| D6 | «N de M condiciones listas» en el cierre, que hoy cuenta el panel | **Quitarlo**: la lista ya dice qué falta. Si se quiere, pedirlo en el contrato |
| D7 | Tipografía de 28 y 16 con negrita en títulos y cifras (guía §3) | **Sí**, actualizando la guía |
| D8 | Densidad y ancho: filas de 44 px y página de 1240 o 1320 px (guía §4) | Filas de **40 px**: cumplen el objetivo táctil de 40 px del encargo y pierden poca densidad frente a los 36 px de la guía. Anchos como el encargo |
| D9 | Instalar Playwright: está en el stack, pero es una dependencia nueva de npm | **Sí, en la fase 0.** Es la única forma de comprobar que la cifra que se ve es la del backend (criterio de `angular-workspace/CLAUDE.md`) y de sacar capturas con respuestas sintéticas. La base local puede tener datos reales y no se usa |
| D10 | Dónde viven el plan y el prototipo | Copiar los dos al repositorio en `docs/estandar-ui/` en la rama de la fase 0. Todo es contenido C1: datos inventados y un logotipo público |

---

## 9. Fases y verificación

Cada fase va en su rama `feature/VCTDC-<n>-<descripción>`, con commits locales (Conventional Commits en español, `Refs: VCTDC-<n>`). No se empuja ni se integra: los comandos quedan preparados para el líder técnico.

| Fase | Contenido | Necesita antes |
|---|---|---|
| 0 · Base | Tokens del tema; marco (menú, logo, barra superior, grupo «Este corte», punto de corte de 720 px); las siete piezas de `shared/` con sus pruebas; ajuste de las existentes; Playwright y su primera prueba (D9) | El número de incidencia, D1 a D10 y la actualización de la guía |
| 1 · Conciliación | Corte, estado de cuenta, errores, cruces por confirmar y voucher | Fase 0 integrada; la actualización de SCR-006 a SCR-011 si cambia su composición aprobada |
| 2 · Resto | Tablero (con el contrato actual), carga, archivos, cortes y corridas, sobrantes, archivo para el ERP, exportables, histórico, auditoría, reglas y acceso | Fase 1 integrada; la actualización de SCR-002 (D4) |

**Al terminar cada fase:**

1. **Construcción y pruebas** en `angular-workspace/`: `npm ci`, `npx ng build --configuration production`, `npx ng test --watch=false` y `npx ng lint`, todo en verde. `npm ci` reemplaza `node_modules`, así que se ejecuta en un `git worktree` aparte o con el `ng serve` del líder técnico parado.
2. **Las cifras son las del backend:** pruebas de Playwright con respuestas sintéticas, comparando cada cifra visible con la de la respuesta. Además, una búsqueda en el diff de `parseFloat`, `Number(` sobre importes, `reduce`, `toFixed` y operadores entre cifras, y una revisión manual.
3. **Accesibilidad:**
   - el contraste de §3.3;
   - recorrido solo con teclado y foco visible;
   - estados con icono y texto;
   - capturas a 1440 y a 400 px, sin desplazamiento horizontal de la página;
   - el panel lateral atrapa y devuelve el foco.
4. **Descripción de la solicitud de cambio** con `docs/desarrollo/plantilla-pr.md`: qué cambió, cómo se verificó, qué quedó fuera (§4) y qué aprobación falta.

---

## 10. Documentos que habría que actualizar

Cada uno se aplica solo con su propia aprobación.

| Documento | Cambio | Cuándo |
|---|---|---|
| `UI_DESIGN_GUIDELINES.md` | §1 logotipo (D1); §2 valores (D2, D3); §3 tamaños y pesos (D7); §4 densidad y anchos (D8); §5 tarjetas y formatos (D4, D5); §6 los colores de cada estado | Antes de la fase 0 |
| `SCREEN_SPECIFICATIONS.md` | SCR-002 como tabla; el grupo «Este corte» del menú; la composición de SCR-006 a SCR-011 y SCR-013 a SCR-018 donde cambie su zona | Antes de las fases 1 y 2 |
| `contrato/` (N2, solicitud de cambio aparte) | C1 a C10, C12 y C13, si se quieren en la pantalla | Cuando el líder técnico lo decida |
| `PANEL_PROTOTYPE.html` (AP-308) | Queda con el aspecto anterior: rehacerlo o marcarlo como superado | Al terminar la fase 2 |
| `docs/03-requirements/` | La carpeta `docs/estandar-ui/` está fuera de las 13 carpetas del espacio de trabajo: mover el plan a `03-requirements/` o dejarlo con el prototipo | Cuando lo decida el líder técnico |

---

## 11. Lo que este plan no hace

- No implementa nada, no crea ramas ni commits y no copia nada al repositorio.
- No cambia el contrato, no añade dependencias y no toca integración continua, Docker ni `.claude/`.
- No cierra las brechas funcionales del inventario (bloques 4 a 8 de `SCREEN_GAP_INVENTORY.md` §3), salvo las de composición que el rediseño resuelve de paso.
- No escribe en Jira.

---

## Historial

| Versión | Fecha | Cambio | Aprobado por |
|---|---|---|---|
| 0.1 | 09-dic-2026 | Versión inicial: paso 0 del encargo del rediseño, con el contraste calculado par por par, el cotejo de cada cifra del prototipo con el contrato y las decisiones D1 a D10 | Líder técnico (AP-310) |
