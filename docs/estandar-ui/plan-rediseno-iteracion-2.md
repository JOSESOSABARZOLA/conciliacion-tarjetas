# Plan técnico de la iteración 2 del rediseño del panel

| Campo | Contenido |
|---|---|
| Documento | Plan técnico de la iteración 2 del rediseño del panel |
| Prompt de origen | PROMPT 22 (implementación incremental); encargo «iteración 2 del panel», paso 0 |
| Versión | 0.1 |
| Estado | **APROBADO por el líder técnico el 09-dic-2026 (AP-316)**, con las recomendaciones de §5. Preparado con AP-315 |
| Fecha | 09-dic-2026 |
| Clasificación | C2 |
| Carpeta | `docs/estandar-ui/`, con la referencia visual en `prototipo-rediseno/iteracion-2/` (5 pantallas `.dc.html`) |
| Base revisada | `main` = `origin/main` = `ac8cd55`, más la rama local `chore/VCTDC-PEND-skill-ui-rediseno` (`85c1a55`, AP-314, solo `.claude/`) |
| Incidencia | `VCTDC-PEND` (I2-D2, AP-316) |

> Como en la iteración 1, el prototipo es especificación, no código. Lo que el contrato no trae **no se muestra**: el panel no suma, no resta, no calcula porcentajes ni cuenta cifras de negocio.

---

## 0. Condiciones previas

| # | Condición | Estado | Qué hace falta |
|---|---|---|---|
| P1 | El prototipo de la iteración 2 en `docs/estandar-ui/prototipo-rediseno/iteracion-2/` | **En el espacio de trabajo**, no en el repositorio. Las cinco pantallas también quedaron sueltas en `prototipo-rediseno/` | Copiarlo al repositorio en la rama de la fase 0, como D10 de la iteración 1 (I2-D1) |
| P2 | `iteracion-2/Main.dc.html`, «el Resumen tal cual debe quedar» | **Es idéntico, byte a byte, al `Main.dc.html` de la iteración 1** que ya está en el repositorio | Nada, salvo confirmar que es el esperado: la referencia del Resumen no cambió |
| P3 | El número de la incidencia `VCTDC-<n>` | **Sin reemplazar** | El líder técnico lo indica. Si no, las ramas siguen con `VCTDC-PEND`, como AP-310 a AP-314 (I2-D2) |
| P4 | La guía visual y las especificaciones de pantallas | `UI_DESIGN_GUIDELINES.md` sigue en 0.3 y `SCREEN_SPECIFICATIONS.md` en 0.10: la propuesta de documentos de la iteración 1 (AP-310) **nunca se aplicó** | Ver §7 |

---

## 1. Fuentes revisadas

| Fuente | Qué se tomó |
|---|---|
| `prototipo-rediseno/iteracion-2/*.dc.html` | El texto, la estructura y los estados de `Corte-v2`, `EstadoCuenta-v2`, `Main-v2` y `Vacios-v2`; `Main.dc.html` es el de la iteración 1 |
| `docs/estandar-ui/plan-rediseno.md` 0.1 (AP-310) | Tokens (§3), límites del contrato C1 a C13 (§4) y decisiones D1 a D10 (§8) |
| `conciliacion-tarjetas/CLAUDE.md`, `angular-workspace/CLAUDE.md` y `.claude/rules/` | Reglas: no recalcular, contrato primero (`apis.md`), dinero con `BigDecimal`, dependencias |
| Código del panel en `ac8cd55` | Cada hallazgo de §2, comprobado archivo por archivo |
| `TableroQueryService.java`, `contrato/openapi/conciliacion-api-v1.yaml` 0.24.0-borrador y `core/api/contrato.ts` | Lo que el tablero calcula y devuelve hoy |
| `node_modules/@angular/material` 22.3.0 | Cómo lee las fechas `NativeDateAdapter` (§3, 1.4) |

---

## 2. Hallazgos del encargo, comprobados en el código

| Punto | Se confirma | Diferencias con el encargo |
|---|---|---|
| 1.1 Icono roto | Sí: `estado-vacio.ts:7`, `vacio: 'punto'`. `bandeja` ya existe en `conc-icono` | — |
| 1.2 Vacíos con falsos filtros | Sí. En el tablero, `tablero.html:46`. En errores, con 0 pendientes y 0 resueltos se ven «0 pendientes · 0 resueltos» y «Ningún error con estos filtros» (`errores.html:142`). En sobrantes, «Sin sobrantes en este corte» con el icono roto | El texto «No hay cortes en la semana del 07 al 13-dic-2026» necesita el periodo del backend (I2-D4) |
| 1.3 Resumen | Sí: el tablero solo trae `tipo`, `bancoId`, `corteId` y `cantidad`, sin importes ni totales | **Los tipos del panel no se generan**: están transcritos a mano en `core/api/contrato.ts`. **No existe el estado de corte `CONCILIADO_BANCO`**: los estados son `ABIERTO`, `CONCILIADO_PERIODO` y `CERRADO` (I2-D3). `TrabajoPendiente.tipo` es texto libre en el contrato, sin `enum`: los tipos nuevos son aditivos. El tablero sin `semana` devuelve el corte más reciente **de cada liquidador**, no «la semana más reciente», y no dice qué periodo es (I2-D4) |
| 1.4 Fechas | Sí: los 7 campos `type="date"` de los 5 archivos citados; `exportacion.spec.ts:60`; además `e2e/pruebas/exportacion.spec.ts:29` y `capturas.spec.ts:57` escriben `2026-11-30` | `NativeDateAdapter.parse` usa `Date.parse`, que lee «09/12/2026» como 12 de septiembre: para escribir `dd/mm/aaaa` hace falta un adaptador propio (I2-D11) |
| 1.5 Códigos visibles | Sí: `estado-cuenta.html:24` (AP-277, Q-113), `exportacion.html:17` (Q-110), `detalle-de-archivo.html:76` (Q-65). La columna «Fuente» de Reglas muestra `parametro.fuente`, que llega del pack | Ningún código en los textos de los `.ts` |
| 1.6 Títulos con el id | Sí, en las seis pantallas; `exportables` ya pone el periodo en el contexto | Las migas ya piden el corte y los bancos (`migas.ts`, con un mapa propio): se puede sacar a un servicio de `core/marco` compartido, sin llamadas nuevas |
| 1.7 Ancho | Sí: `marco.scss:161`, 1240 px; `con-panel`, 1320 px | Cambia D8 de AP-310 (I2-D7) |
| 1.8 Motivos | Sí: `errores.html:15` y `exportacion.ts:95` | `opciones().plantillas[].lineas` existe en el contrato. `Vacios-v2` muestra también «Preparar: Sin archivos nuevos que preparar», que en el corte ya tiene su motivo |
| 1.9 Paginación | Sí, en 9 pantallas: las 7 citadas más exportables y cruces | «1–50» es `page × size`: aritmética de presentación (I2-D8) |
| 1.10 Chips | Sí: vouchers 10 estados más «Todos», errores 6 más «Todos» y sobrantes 6 más «Todos». El estado de cuenta ya lleva el conteo del servidor | — |
| 1.11 Columnas vacías | Sí: «Marca» y «Documento del ERP» en `transacciones-del-corte.html`, «Acciones» en el estado de cuenta y «Depurado» en el histórico | — |
| 1.12 Estado de cuenta | Sí | La búsqueda y las 20 filas de los créditos sin liquidación filtran en el navegador una lista que ya llegó: no se muestra ningún conteo filtrado (I2-D9) |
| 1.13 Corte | En parte. La barra ya tiene `min-width: 4px`. **«X de 6» ya no está** (D6, AP-310). **No hay tarjeta «Cruces débiles»**: las cuatro son vales, cruce, esperando al banco y errores | En `Corte-v2`, la cuarta tarjeta es «Cruces débiles por confirmar», con importe y «Confirmar»; «Esperando al banco» sale de las tarjetas (I2-D12) |
| 1.14 Otros | Sí: «Se pueden elegir en su lugar» (`cruces-propuestos.html:176`); la huella entera (`exportacion.html:209`); la rejilla en `minmax(min(22rem, 100%), 1fr)`; «Estado» en texto libre en el histórico; el valor del parámetro con `| json` y `gitCommit` entero en Reglas; `logo-veris.png` | Las etiquetas legibles de los parámetros acoplan el panel a los nombres de cada pack (I2-D13) |

**Hallazgos que el encargo no cita:**

- **E1.** El tablero tutea: «No tienes trabajo pendiente.» y «Carga tu primer archivo.». El panel habla de usted.
- **E2.** El título del tablero es «Inicio»; el prototipo dice «Resumen de conciliación».
- **E3.** El menú del prototipo de la iteración 2 lleva la insignia «Cruces por confirmar 2» (C7), que la parte A no pide.

---

## 3. Plan por punto

Las pruebas nuevas llevan su identificador DEC-035: desde `CP-RNF070-34` las de presentación y accesibilidad. Los casos de la parte A se numeran al escribir sus pruebas.

| Punto | Qué se hace | Archivos | Prueba | Contrato |
|---|---|---|---|---|
| 1.1 | `vacio: 'bandeja'` | `shared/estado-vacio/estado-vacio.ts` | Spec: cada tipo usa un icono de la lista de iconos para vacíos | No |
| 1.2 | `TipoDeVacio` con `sin-periodo`; textos de `Vacios-v2`; «Limpiar filtros» solo con un filtro activo, y los filtros activos en una línea | `estado-vacio.ts`, `tablero.*`, `errores.*`, `sobrantes.*`, `exportables.*` | Spec de cada pantalla: sin datos frente a sin resultados; e2e del tablero con una semana sin cortes | `sin-periodo` con el rango necesita I2-D4; sin él: «No hay cortes que incluyan el 09-dic-2026» |
| 1.3 B | Encabezado, cuatro tarjetas, «Qué requiere acción», «Dinero en riesgo por liquidador», salud con «Últimas 6 semanas» y liquidadores sin corte en un `<details>`, como `Main.dc.html`, más el selector de `Main-v2` | `features/tablero/*`; transcripción de los tipos en `core/api/contrato.ts` | Specs y e2e: cada cifra visible es la de la respuesta sintética; el minigráfico con su `aria-label` | Parte A (§4). Lo que no se apruebe se omite |
| 1.4 | `mat-datepicker` con un adaptador propio, `dd/mm/aaaa`, y `AAAA-MM-DD` hacia la API | Los 5 archivos; `core/fechas/adaptador-de-fechas.ts` (nuevo); `app.config.ts` o los `providers` de cada ruta (I2-D11) | Spec del adaptador (lectura y formato, fechas inválidas, 29-feb); specs y e2e que escribían `2026-11-30` | No |
| 1.5 | Los códigos pasan a comentarios HTML | `estado-cuenta.html`, `exportacion.html`, `detalle-de-archivo.html` | Spec o búsqueda en la verificación: ningún código del patrón en el texto visible | «Fuente» de Reglas: propuesta al pack de separar la fuente legible de la referencia interna (I2-D13) |
| 1.6 | Título «Pantalla · Liquidador»; contexto «Corte del … al …». En el corte, el h1 es el liquidador | Las 6 pantallas y `corte.html`; `core/marco/corte-en-pantalla.ts` (nuevo), compartido con `migas.ts` | Specs de los títulos; e2e: una sola petición del corte por pantalla | No |
| 1.7 | `--conc-ancho-pagina-datos: 1600px` y `data.datos` en las 7 rutas | `styles.scss`, `marco.*`, `app.routes.ts` | e2e a 1366, 1920 y 400 px: el ancho del contenido y sin desplazamiento horizontal | No |
| 1.8 | Motivo visible con `aria-describedby` en «Reprocesar pendientes»; en exportación, el motivo «Todo lo conciliado ya está en un archivo generado» cuando todas las `plantillas[].lineas` son 0 (una comparación, no una suma) | `errores.*`, `exportacion.ts` | Specs: botón deshabilitado y motivo leído | No |
| 1.9 | `shared/paginacion`: «1–50 de 3.567 vouchers», «Página 1 de 72» con `totalPages` del servidor | `shared/paginacion/*` (nuevo) y las 9 pantallas | Spec de la pieza; e2e de una lista | No (I2-D8) |
| 1.10 | `mat-select` «Estado» en vouchers, errores y sobrantes; en el estado de cuenta, los chips en 0 al final con borde discontinuo | `transacciones-del-corte.*`, `errores.*`, `sobrantes.*`, `chips-de-filtro.ts` | Specs: el filtro sigue en la dirección | No |
| 1.11 | `columnasConDatos(filas, columnas)` | `shared/tablas/columnas-con-datos.ts` (nuevo) y las 4 tablas | Spec de la función; spec de una tabla | No |
| 1.12 | Resultados sin ceros y «Sin casos: …»; «Acreditación» en dos líneas; «Fecha de pago» con el origen solo para el lector; créditos sin liquidación en `<details>` con `resumen.creditosSinLiquidacion` | `estado-cuenta.*` | Specs y e2e del estado de cuenta | No (I2-D9) |
| 1.13 | Segmentos de al menos 6 px; `align-items: start`; «Cruces débiles por confirmar» como cuarta tarjeta; «Errores abiertos» en 0 con icono de éxito; pendientes del cierre primero; sin la tabla «Liquidaciones», con un enlace al estado de cuenta | `barra-de-composicion.ts`, `corte.*` | Specs y e2e del corte | No (I2-D12) |
| 1.14 | Cruces: «Se pueden elegir en su lugar» solo si es mayor que 0. Exportación: huella abreviada con botón para copiar (`Clipboard` del CDK) y rejilla de 320 px. Histórico: «Estado» con `mat-select`. Reglas: listas en lugar de JSON y el commit en 7 caracteres, con el completo en `title` y un botón para copiar. Logo: `<picture>` con el SVG si existe y el PNG de respaldo | `cruces-propuestos.html`, `exportacion.*`, `historico.*`, `reglas.*`, `navegacion.ts`, `marco.html` | Specs de cada uno | Histórico «Resumen» estructurado: propuesta de contrato aparte. Logo SVG: pedirlo al cliente (Q-61) |
| E1, E2 | Usted en el tablero; título «Resumen de conciliación» | `tablero.html` | Spec del tablero | No |

---

## 4. Parte A: contrato 0.25.0-borrador, backend y tipos del panel

La propuesta del contrato 0.25.0-borrador que dejó pendiente AP-313 se reorienta a esta parte A. El resto de su lista (C4, C6, C7 y las llaves) queda para una versión posterior, salvo que el líder técnico la sume.

**Orden obligatorio** (`.claude/rules/apis.md`):

1. Una solicitud de cambio que **solo** modifica el YAML. El líder técnico aprueba el diff concreto.
2. El backend con TDD.
3. La transcripción de los tipos del panel.

Todos los campos son opcionales o nulos.

| # | Recurso y campo | Cálculo en el backend (`BigDecimal`, escala 2) |
|---|---|---|
| A1 | `Tablero.totales`: `liquidadores`, `pendientes`, `pendientesErrores`, `pendientesDebiles`, `pendientesDecisionesBanco`, `montoEnRiesgo`, `montoEnErrores`, `montoSinAcreditar`, `conciliadosConBanco`, `registradosEnErp` | Suma o conteo de las tarjetas de la respuesta |
| A2 | `TarjetaDeBanco.montoEnErrores` | `montos.erroresAbiertos` de la última corrida completada |
| A3 | `TarjetaDeBanco.montoSinAcreditar` | Suma del valor a pagar de las liquidaciones «sin acreditar» (I2-D3) |
| A4 | `TarjetaDeBanco.montoEnRiesgo` | A2 + A3 |
| A5 | `TarjetaDeBanco.historialCruce: { corteId, fechaHasta, pctCruce }[]` | Los 6 cortes más recientes del liquidador, hasta el de la semana |
| A6 | `TrabajoPendiente.monto`, `prioridad` (1, 2 o 3) y `liquidacion`; `tipo` admite además `FALTA_PAGO`, `DECIDIR_BANCO` y `SIN_CORRIDA` | Según el encargo. Orden: prioridad y luego monto descendente |
| A7 | **Propuesto por este plan:** `Tablero.totales.tareas` y `Tablero.totales.urgentes` | Para «Ver las N tareas» y «N urgentes» sin contar en el navegador (I2-D6) |
| A8 | **Propuesto por este plan:** `Tablero.periodo: { desde, hasta }`, `diaAnterior` y `diaSiguiente` (nulos si no hay) | El rango que se muestra y adónde llevan las flechas, sin aritmética de fechas en el panel (I2-D4) |

**Pruebas:**

- TDD de A1 a A4 con centavos, la cobertura de DEC-033 y un caso sin corrida completada.
- El orden de A6.
- Una prueba de controlador que compara lo publicado con el YAML.
- Verificación: `env -u SPRING_PROFILES_ACTIVE mvn -B verify`, en primer plano y sin el backend del líder técnico corriendo.

**Archivos:**

- `contrato/openapi/conciliacion-api-v1.yaml` (validado con `python yaml`);
- `TableroQueryService.java` y sus pruebas;
- `TableroResponse.java`;
- las consultas que hagan falta en `EstadoDeCuentaQueryService` y `CorridaQueryService` (solo lectura);
- `core/api/contrato.ts`.

---

## 5. Decisiones que pide el plan

| # | Decisión | Recomendación |
|---|---|---|
| I2-D1 | Copiar al repositorio el prototipo de la iteración 2 y este plan (`docs/estandar-ui/`) | **Sí**, en la rama de la fase 0, como D10. Todo es C1: datos inventados y nombres de liquidadores públicos |
| I2-D2 | Número de la incidencia | Que el líder técnico lo indique. Si no, `VCTDC-PEND` |
| I2-D3 | Definiciones de la parte A | **«Conciliado con el banco»**: el estado de cuenta del corte tiene todas sus liquidaciones conciliadas, `conciliadas = liquidaciones > 0`. Es lo mismo que «12 de 12» de la salud; `CONCILIADO_BANCO` no existe. **«Registrado en el ERP»**: `numeroDiarioAx` no nulo. **«Sin acreditar»**: las liquidaciones en rojo, «falta el pago» (sin acreditación, propuesta rechazada o ninguno de los créditos posibles era el pago); sin las amarillas, que están por decidir, ni las grises, que se pagan el mes siguiente. **`totales.liquidadores`**: los que tienen corte en la semana |
| I2-D4 | El periodo del tablero (A8) | **Sí.** Sin él, el panel tendría que calcular semanas y no podría: el corte de cada liquidador tiene sus propias fechas (el de ejemplo va de miércoles a martes) |
| I2-D5 | Tipos nuevos de `TrabajoPendiente` | **Sí**: `tipo` es texto libre en el contrato. El panel muestra un texto genérico para un tipo que no conoce |
| I2-D6 | «Ver las N tareas» y «N urgentes» (A7) | **Sí, con A7.** Sin A7: la lista completa, sin enlace ni etiqueta |
| I2-D7 | Ancho de 1600 px para las pantallas de datos | **Sí**: cambia D8 de AP-310 para 7 pantallas; las demás siguen en 1240 y 1320 px |
| I2-D8 | «1–50 de N» en la paginación | **Sí**, anotado como formato de los metadatos de la página, no como cifra de negocio. El total y las páginas, los del servidor |
| I2-D9 | Búsqueda y páginas de 20 en los créditos sin liquidación | Filtrar en el navegador la lista recibida y «Mostrar 20 más», **sin conteo filtrado**. El conteo y el monto, los de `resumen` |
| I2-D10 | Capturas en `docs/estandar-ui/capturas-iteracion-2/` del repositorio | **Fuera del repositorio**, como dice la skill (AP-314), y citadas en la solicitud de cambio. Si se quieren en el repositorio, también se actualiza la skill |
| I2-D11 | Adaptador de fechas | Una subclase propia de `NativeDateAdapter` que lee y escribe `dd/mm/aaaa` (sin dependencias). Se mide el paquete inicial (hoy 456 kB de 500): si crece más de unos 10 kB, se provee en las rutas y no en `app.config.ts` |
| I2-D12 | Tarjetas y tabla del corte | **Como `Corte-v2`**: «Cruces débiles por confirmar» en lugar de «Esperando al banco», que sigue en la composición, y la tabla «Liquidaciones» se cambia por un enlace al estado de cuenta (cambia SCR-008) |
| I2-D13 | Etiquetas de los parámetros y «Fuente» de Reglas | Propuesta al pack o al contrato (`etiqueta` y `fuente` legible). Mientras tanto, el panel muestra el nombre técnico y no mantiene un diccionario por pack |
| I2-D14 | Insignias del menú (E3, C7) | Fuera de esta iteración |

---

## 6. Fases y verificación

| Fase | Contenido | Necesita antes |
|---|---|---|
| 0 · Panel sin contrato | I2-D1; 1.1, 1.2 (salvo el rango), 1.4 a 1.14, E1 y E2; las piezas `shared/paginacion` y `columnasConDatos` | Aprobación de este plan, I2-D2 e I2-D7 a I2-D13 |
| A1 · Contrato | Solicitud de cambio solo del YAML, 0.25.0-borrador | I2-D3 a I2-D6 y la aprobación del diff |
| A2 · Backend | §4 con TDD | A1 aprobada |
| B · Resumen | 1.3 B y el rango de 1.2 | A2 terminada; si la parte A no se aprueba, se hace con lo que exista y se omite lo demás |

**Al terminar cada fase:**

1. En `angular-workspace/`: `npm ci`, `npx ng build --configuration production` (sin aviso del presupuesto), `npx ng test --watch=false` y `npx ng lint`. `npm ci` va en un worktree aparte, nunca con el `ng serve` del líder técnico corriendo.
2. Con backend: `env -u SPRING_PROFILES_ACTIVE mvn -B verify`.
3. e2e con `conApiSintetica` (`sinRespuesta` vacío): cada cifra visible es la de la respuesta. A 1366, 1920 y 400 px, la caja de cada tarjeta queda dentro de la pantalla.
4. Accesibilidad WCAG 2.2 AA: contraste, teclado, foco visible, estados con icono y texto, y los motivos de los botones deshabilitados leídos por el lector de pantalla.
5. Búsqueda en el diff de `parseFloat`, `Number(` sobre importes, `reduce`, `toFixed` y operadores entre cifras, más una revisión manual.
6. Capturas antes y después a 1366 y 400 px (I2-D10).
7. Rama `feature/VCTDC-<n>-iteracion-2-panel`, commits locales y la descripción de la solicitud de cambio con `docs/desarrollo/plantilla-pr.md`. Los comandos de integración quedan para el líder técnico.

---

## 7. Documentos que habría que actualizar

Cada uno se aplica solo con su propia aprobación.

| Documento | Cambio |
|---|---|
| `UI_DESIGN_GUIDELINES.md` 0.3 | Lo de la iteración 1 (propuesta 0.4 de AP-310, sin aplicar; habría que regenerarla) más el ancho de datos, los tipos de vacío, la paginación y las fechas |
| `SCREEN_SPECIFICATIONS.md` 0.10 | SCR-002 (Resumen), SCR-008 (corte sin la tabla de liquidaciones), SCR-011 (estado de cuenta) y los títulos de las pantallas de un corte |
| `API_CONTRACTS.md` y `API_CATALOG.md` (OPA-004) | La parte A |
| `.claude/skills/implementacion-frontend/estandar-ui.md` (N2) | Ancho de datos, `sin-periodo`, `shared/paginacion`, fechas y columnas vacías |

---

## 8. Lo que este plan no hace

- No implementa nada, no crea ramas ni commits y no copia nada al repositorio.
- No cambia el contrato ni añade dependencias de npm.
- No toca integración continua, Docker ni `.claude/`.
- No escribe en Jira.

---

## Historial

| Versión | Fecha | Cambio | Aprobado por |
|---|---|---|---|
| 0.1 | 09-dic-2026 | Versión inicial: paso 0 del encargo de la iteración 2, con cada hallazgo comprobado en `ac8cd55`, la parte A del contrato y las decisiones I2-D1 a I2-D14 | Líder técnico (AP-316) |
