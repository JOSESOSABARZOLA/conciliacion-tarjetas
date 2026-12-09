# Prototipo del rediseño del panel de conciliación

Referencia visual para aplicar el rediseño tipo dashboard al panel Angular. **No es código de producción**: cada archivo `.dc.html` es una pantalla del lienzo de diseño, con sus estilos en línea y en un bloque `<style>` dentro de `<helmet>`. Léelos como especificación: colores, espaciados, jerarquía, textos y estados.

Los datos son inventados. Las cifras que el contrato actual no trae (ver el prompt, sección «Límites del contrato») son solo ilustrativas.

| Archivo | Pantalla | Funcionalidad en Angular |
| --- | --- | --- |
| Acceso.dc.html | Acceso | `features/acceso` |
| Main.dc.html | Resumen de la semana (tablero) | `features/tablero` |
| Carga.dc.html | Carga de archivos | `features/carga` |
| Archivos.dc.html | Archivos recibidos + detalle | `features/ingesta` (+ `detalle-de-archivo`) |
| Cortes.dc.html | Cortes y corridas | `features/corridas` |
| Corte.dc.html | Detalle del corte | `features/corte` (+ `balance-de-la-corrida`, `transacciones-del-corte`) |
| EstadoCuenta.dc.html | Estado de cuenta del corte | `features/estado-cuenta` |
| Errores.dc.html | Bandeja de errores + rastro | `features/errores` (+ `rastro-del-error`) |
| Cruces.dc.html | Cruces por confirmar | `features/cruces-propuestos` |
| Voucher.dc.html | Detalle del voucher | `features/voucher` |
| Sobrantes.dc.html | Sobrantes | `features/sobrantes` |
| ExportacionErp.dc.html | Archivo para el ERP | `features/exportacion` |
| Exportables.dc.html | Exportables | `features/exportables` |
| Historico.dc.html | Histórico | `features/historico` |
| Auditoria.dc.html | Auditoría | `features/auditoria` |
| Reglas.dc.html | Reglas por liquidador | `features/reglas` |

`canvas.json` es el índice del lienzo (posiciones y títulos). `logo-veris.png` es el logo que se usó (113 × 63 px; conviene pedir la versión SVG).
