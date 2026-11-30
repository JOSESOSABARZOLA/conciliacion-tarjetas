# Cómo escribir un pack

Un pack es la configuración de un liquidador en YAML: qué archivos llegan, con qué columnas, cómo se cruzan, qué se calcula y qué se envía a Business Central. **Un pack no tiene código.** Lo propio de cada banco va en su pack, nunca en el núcleo (DEC-008). La estructura de las carpetas está en [../../config/README.md](../../config/README.md); el contrato completo es DOC-013 §3.1.

## Archivos

| Archivo | Qué describe | Esquema |
|---|---|---|
| `bank.yaml` | Identidad, marcas, bancos receptores, calendario y facturación de comisiones | `config/schema/bank.schema.json` |
| `layouts/<insumo>.yaml` | Un insumo: canal, formato, columnas y su campo canónico, exclusiones y derivados | `layout.schema.json` |
| `matching.yaml` | Niveles de cruce, sus llaves y el catálogo de motivos de error | `matching.schema.json` |
| `calculos.yaml` | Fórmulas que se verifican, comisión, impuestos con vigencias y rechazos | `calculos.schema.json` |
| `contabilizacion.yaml` | El archivo para Business Central. Su contrato es provisional | `contabilizacion.schema.json` |

El pack común (`config/common/`) lleva `common.yaml`, `campos-canonicos.yaml`, `feriados-<país>.yaml` y sus `layouts/`.

## Convenciones

- **Nombres canónicos.** Todo `destino`, llave o campo es un nombre de `config/common/campos-canonicos.yaml` (DEC-011). Una columna que no se usa lleva `destino: ignorar` y solo se guarda en el registro original.
- **Importes y tasas, como texto:** `tasa: "10.00"`, nunca `tasa: 10.00`. El esquema rechaza los números con decimales y el lector nunca usa coma flotante (R-09).
- **Fechas, como texto**, en formato `AAAA-MM-DD`.
- **Lo que no consta: `POR_CONFIRMAR`.** Se admite en cualquier campo de texto y en los valores de las listas cerradas que lo incluyen. No se inventa ningún valor.
- **Cada dato con su fuente**, en un comentario: la regla (`DIN-10`), la pregunta abierta (`Q-46`) o el documento.
- **`pack_version`** es una versión semántica y sube en cada cambio. Un pack empieza en `0.9.0`, en `modo: borrador`.

## Validaciones

Se ejecutan en la construcción, sobre el `config/` real, y al arrancar la aplicación. Un pack que no las pasa queda deshabilitado; los demás siguen.

| Regla | Qué comprueba | Estado |
|---|---|---|
| V1 | Cada archivo se lee como YAML (sin claves repetidas) y cumple su esquema. Están todos los archivos obligatorios, ninguno ajeno, y cada `layout.id` es único | Activa |
| V2 | `banco.id` es igual a la carpeta, y `schema_version` es una de las que admite el motor (hoy, la 1) | Activa |
| V3 | Las llaves de cruce, los destinos y derivados de los layouts, las llaves de unión y los campos de los cálculos existen en `campos-canonicos.yaml` | Activa |
| V4 | Cada columna de una plantilla del archivo para BC es un campo canónico, una constante (`'TEXTO'` o un número) o una expresión | Activa |
| V5 | Las vigencias de cada impuesto no se solapan ni dejan huecos, y solo la última queda abierta. Con una fecha por confirmar no se comprueban | Activa |
| V6 | Los `POR_CONFIRMAR`. Son críticos los de las llaves de cruce, las fórmulas, las cuentas, el canal del archivo para BC y el origen de una llave, también en el layout de la contraparte. En `borrador` todos son avisos; en `produccion`, un crítico deshabilita el pack | Activa |
| V7 | Todo nivel débil tiene `requiere_validacion_manual: true` (D-3) | Activa |
| V8 | Cada `parser_plugin` declarado existe | Al desplegar, en `conciliacion-batch`. Todavía no hay plugins (llegan con TSK-013), así que un layout que declara uno deshabilita su pack |
| V9 | `matching.yaml` no declara `ecuacion_control` ni `estados`, que son del núcleo (D-6) | Activa |
| V10 | Cada expresión compila en el evaluador propio (DEC-009, DEC-061), y cada condición da verdadero o falso | Activa. Una expresión que no compila deshabilita el pack en cualquier modo |
| V11 | Todo estado de cuenta es inmutable, y todo complemento declara `union.llaves` | Activa |
| V12 | `calendario.feriados_ref` es un calendario del pack común. Los `layout_ref` hacia el común llegarán con la versión 2 del esquema (D-4) | Activa |
| VF-20 | La marca no es llave de cruce: se reclasifica | Activa |

## Expresiones

Las condiciones, los derivados, las fórmulas y las columnas calculadas del archivo para BC son expresiones. Las compila el evaluador propio del núcleo, con una gramática cerrada (DEC-009, DEC-061):

| Elemento | Qué se puede escribir |
|---|---|
| Campos | Los nombres de `campos-canonicos.yaml`; el tipo de cada uno se comprueba al compilar |
| Literales | `'texto'`, con `''` para una comilla dentro; cifras como `100.00` (siempre exactas, nunca en coma flotante); `true`, `false` y `null`; listas fijas como `['a', 'b']` |
| Operadores | `==`, `!=`, `<`, `<=`, `>`, `>=`; `+`, `-` y `*`, sin división; `and`, `or` y `not`; `in` |
| Funciones | `ultimos_digitos(campo, n)`, `ultimo_dia_habil_mes(fecha)`, `siguiente_dia_habil(fecha)` y `parametro('clave')`. `suma(...)` compila, pero todavía no se evalúa: su ámbito está por definir |

Cómo se comportan:
- **Las cifras se comparan por su valor:** `1.0 == 1.00` es verdadero.
- **Comparar con un campo vacío da falso,** salvo con `== null` o `!= null`.
- **Una operación aritmética con un campo vacío no da resultado:** el registro queda observado.
- **Una condición que da vacío no se cumple.**

No hay llamadas a métodos, tipos ni constructores. Una regla en lenguaje natural no compila: se reescribe con estos elementos o queda `POR_CONFIRMAR`.

## Comprobar un pack

```bash
mvn -B -pl conciliacion-core test -Dtest=PacksDelRepositorioTest   # los packs de config/; un error dice archivo, ubicación y regla
mvn -B verify                                                       # lo mismo dentro de la construcción completa
```

Los avisos son la lista que hay que resolver con VERIS antes de pasar un pack a `produccion`: lo que queda por confirmar y las expresiones que faltan por compilar. Al arrancar, el registro dice cuántos quedan. Con el nivel `DEBUG` de `DespliegueDePacks`, da la lista completa. Pasar a `produccion` es un cambio de `modo` en una solicitud de cambio que aprueba el líder técnico.
