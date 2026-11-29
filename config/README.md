# Packs de los liquidadores y configuración común

| Carpeta | Qué va |
|---|---|
| `schema/` | Esquemas JSON de los cinco tipos de archivo de un pack: `bank`, `layout`, `matching`, `calculos`, `contabilizacion` |
| `common/` | `campos-canonicos.yaml` (fuente única de nombres canónicos), `feriados-ecuador.yaml` (valor por omisión) y `layouts/` compartidos (estados de cuenta y reporte de cuentas por cobrar del ERP) |
| `banks/<id>/` | Un pack por liquidador: `bank.yaml`, `matching.yaml`, `calculos.yaml`, `contabilizacion.yaml`, `layouts/<insumo>.yaml`; además `samples/` y `golden/` |

Liquidadores: `diners`, `guayaquil`, `internacional`, `pacificard` (Banco del Pacífico), `solidario`, `bolivariano` y `produbanco` (esqueleto en borrador hasta tener sus reglas).

Reglas:

- `banco.id` es el nombre de la carpeta.
- Un pack no contiene código; los plugins de parser viven en `conciliacion-batch`.
- Un pack inválido rompe la construcción.
- En `samples/` y `golden/` solo hay datos **sintéticos**, o anonimizados con aprobación. **Nunca archivos reales.**
- Los golden files van en `golden/GLD-<código>-<nnn>/`, con `entrada/`, `esperado/` y `LEEME.md`. Regenerar una salida esperada requiere aprobación.
- Ni `samples/` ni `golden/` entran en la imagen de producción.
- Cambiar un pack es un cambio de código: pasa por una solicitud de cambio revisada.
