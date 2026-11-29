# Packs de los liquidadores y configuración común

| Carpeta | Qué va |
|---|---|
| `schema/` | Esquemas JSON (2020-12). Hay cinco para los tipos de archivo de un pack: `bank`, `layout`, `matching`, `calculos` y `contabilizacion`. Hay tres más para el pack común: `common`, `campos-canonicos` y `feriados` |
| `common/` | El pack común, que no tiene banco (DEC-058). Lleva su manifiesto `common.yaml`; `campos-canonicos.yaml`, la fuente única de nombres canónicos; `feriados-ecuador.yaml`; y `layouts/`, con los layouts compartidos: el reporte de cuentas por cobrar de BC y, más adelante, los estados de cuenta |
| `banks/<id>/` | Un pack por liquidador: `bank.yaml`, `matching.yaml`, `calculos.yaml`, `contabilizacion.yaml` y `layouts/<insumo>.yaml`, además de `samples/` y `golden/` |

## Estado de los packs

| Pack | Estado |
|---|---|
| Común | En `borrador`. El reporte de BC es provisional y sin muestra (P-OCT-04). El calendario de feriados está vacío hasta que se resuelva Q-40 |
| `diners` | En `borrador`. Tiene las 32 columnas del Excel del SFTP y el cruce exacto provisional (lote, vale y autorización; AP-186). Todavía no tiene cruce débil (AP-186). El archivo para BC es provisional |
| `guayaquil`, `internacional`, `pacificard` (Banco del Pacífico), `solidario`, `bolivariano` y `produbanco` | Carpeta vacía hasta tener sus reglas |

## Reglas

- `banco.id` es el nombre de la carpeta.
- Un pack no contiene código; los plugins de parser viven en `conciliacion-batch`.
- **Un pack inválido rompe la construcción.** De eso se encarga `PacksDelRepositorioTest` en `conciliacion-core`. Cómo escribir un pack y qué comprueba cada validación: [../docs/packs/como-escribir-un-pack.md](../docs/packs/como-escribir-un-pack.md).
- Lo que una fuente no dice queda `POR_CONFIRMAR`. Un pack en `borrador` lo admite con avisos; en `produccion`, un campo crítico por confirmar lo deshabilita (V6).
- En `samples/` y `golden/` solo hay datos **sintéticos**, o anonimizados con aprobación. **Nunca archivos reales.**
- Los golden files van en `golden/GLD-<código>-<nnn>/`, con `entrada/`, `esperado/` y `LEEME.md`. Regenerar una salida esperada requiere aprobación.
- Ni `samples/` ni `golden/` entran en la imagen de producción.
- Cambiar un pack es un cambio de código: pasa por una solicitud de cambio revisada.
