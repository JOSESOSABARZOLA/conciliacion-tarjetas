# Cómo escribir un pack

Un pack es la configuración de un liquidador en YAML: qué archivos llegan, con qué columnas, cómo se cruzan, qué se calcula y qué se envía a Business Central. **Un pack no tiene código.** Lo propio de cada banco va en su pack, nunca en el núcleo (DEC-008). La estructura de las carpetas está en [../../config/README.md](../../config/README.md); el contrato completo es DOC-013 §3.1.

## Archivos

| Archivo | Qué describe | Esquema |
|---|---|---|
| `bank.yaml` | Identidad, marcas, bancos receptores, calendario y facturación de comisiones | `config/schema/bank.schema.json` |
| `layouts/<insumo>.yaml` | Un insumo: canal, formato, columnas y su campo canónico, exclusiones y derivados | `layout.schema.json` |
| `matching.yaml` | Niveles de cruce, sus llaves y el catálogo de motivos de error | `matching.schema.json` |
| `calculos.yaml` | Fórmulas que se verifican, comisión, impuestos con vigencias y rechazos. `rechazos.condicion` es la expresión que dice qué vale rechazó el liquidador: la corrida lo aparta del cruce (DEC-008 §2.4; AP-191). `rechazos.catalogo_causales` es un texto mientras no se tenga, o la lista de causales del liquidador (`codigo`, `descripcion` y `abreviada`, con sus textos sin reescribir): explica la causal en la bandeja de errores y en el reporte para el liquidador, pero no decide el rechazo (AP-280) | `calculos.schema.json` |
| `contabilizacion.yaml` | El archivo para Business Central. Su contrato es provisional | `contabilizacion.schema.json` |

El pack común (`config/common/`) lleva `common.yaml`, `campos-canonicos.yaml`, `feriados-<país>.yaml` y sus `layouts/`. En `common.yaml`, `parametros` da el valor por omisión de los parámetros que usan sus layouts con `parametro('clave')`, con su fuente: hoy, `perfiles_excluidos` del reporte de BC (RB-12). Es un texto, `true` o `false`, o una lista de textos; nunca un número, por R-09. Serán editables con HU-054 (D-9); mientras tanto, cambiar uno es una versión nueva del pack (AP-190).

## Convenciones

- **Nombres canónicos.** Todo `destino`, llave o campo es un nombre de `config/common/campos-canonicos.yaml` (DEC-011). Una columna que no se usa lleva `destino: ignorar` y solo se guarda en el registro original.
- **Importes y tasas, como texto:** `tasa: "10.00"`, nunca `tasa: 10.00`. El esquema rechaza los números con decimales y el lector nunca usa coma flotante (R-09).
- **Fechas, como texto**, en formato `AAAA-MM-DD`.
- **Lo que no consta: `POR_CONFIRMAR`.** Se admite en cualquier campo de texto y en los valores de las listas cerradas que lo incluyen. No se inventa ningún valor.
- **Valores provisionales, solo para datos sintéticos.** Junto a un `origen` o un `formato` `POR_CONFIRMAR`, `origen_provisional` y `formato_provisional` dicen con qué nombre de columna o con qué formato se lee mientras tanto (AP-188, decisión 2). Junto a la `fuente` `POR_CONFIRMAR` de una columna de plantilla, `fuente_provisional` dice con qué se llena (AP-192). Cada uno lleva su fuente o la marca de inventado. V4 comprueba que la fuente provisional sea un campo canónico o una constante; V6 avisa de todos y no deja pasar el pack a producción.
- **Cada dato con su fuente**, en un comentario: la regla (`DIN-10`), la pregunta abierta (`Q-46`) o el documento.
- **`pack_version`** es una versión semántica y sube en cada cambio. Un pack empieza en `0.9.0`, en `modo: borrador`.
- **Desplegar una versión nueva con archivos ya cargados.** Una liquidación que se validó con la versión anterior y todavía no se concilió se vuelve a validar con la nueva al lanzar la corrida de su corte. La corrida lo avisa en su resultado. Si el archivo ya no pasa, la corrida no se lanza (AP-282). Un cambio de layout que rechace archivos ya recibidos obliga a anularlos.

## Validaciones

Se ejecutan en la construcción, sobre el `config/` real, y al arrancar la aplicación. Un pack que no las pasa queda deshabilitado; los demás siguen.

| Regla | Qué comprueba | Estado |
|---|---|---|
| V1 | Cada archivo se lee como YAML (sin claves repetidas) y cumple su esquema. Están todos los archivos obligatorios, ninguno ajeno, y cada `layout.id` es único. En el catálogo de causales de rechazo ningún código se repite, tampoco con ceros a la izquierda (AP-280) | Activa |
| V2 | `banco.id` es igual a la carpeta, y `schema_version` es una de las que admite el motor (hoy, la 1) | Activa |
| V3 | Las llaves de cruce, los destinos y derivados de los layouts, las llaves de unión, los campos del cuadre por bloque y los de los cálculos existen en `campos-canonicos.yaml`. El `campo_fecha_pago` del cuadre, además, es un campo de tipo `fecha` del mismo layout. La marca por archivo es un valor del campo canónico `marca` y una de las de `banco.marcas` | Activa |
| V4 | Cada columna de una plantilla del archivo para BC es un campo canónico, una constante (`'TEXTO'` o un número) o una expresión | Activa |
| V5 | Las vigencias de cada impuesto no se solapan ni dejan huecos, y solo la última queda abierta. Con una fecha por confirmar no se comprueban | Activa |
| V6 | Los `POR_CONFIRMAR`. Son críticos los de las llaves de cruce, las fórmulas, las cuentas, el canal del archivo para BC y el origen de una llave, también en el layout de la contraparte. En `borrador` todos son avisos; en `produccion`, un crítico deshabilita el pack. Un `origen_provisional`, `formato_provisional` o `fuente_provisional` solo vale junto a un `POR_CONFIRMAR`, y en `produccion` deshabilita el pack | Activa |
| V7 | Todo nivel débil tiene `requiere_validacion_manual: true` (D-3) | Activa |
| V8 | Cada `parser_plugin` declarado existe | Al desplegar, en `conciliacion-batch`. Todavía no hay plugins (llegan con TSK-013), así que un layout que declara uno deshabilita su pack |
| V9 | `matching.yaml` no declara `ecuacion_control` ni `estados`, que son del núcleo (D-6) | Activa |
| V10 | Cada expresión compila en el evaluador propio (DEC-009, DEC-061), y cada condición da verdadero o falso. Cada causal del catálogo de causales, sola, cumple la condición de rechazo (AP-280) | Activa. Una expresión que no compila, o una causal que contradice la condición, deshabilita el pack en cualquier modo |
| V11 | Todo estado de cuenta es inmutable, y todo complemento declara `union.llaves` | Activa |
| V12 | `calendario.feriados_ref` es un calendario del pack común. Los `layout_ref` hacia el común llegarán con la versión 2 del esquema (D-4) | Activa |
| VF-20 | La marca no es llave de cruce: se reclasifica | Activa |

## Cómo lee un layout el parser declarativo

El núcleo lee el archivo con su layout (`core/parsing`; HU-015 a HU-017), sin código propio de ningún banco:

| Elemento del layout | Qué hace |
|---|---|
| `archivo.hoja`, `archivo.fila_inicio_datos`, `archivo.tiene_cabecera` | La hoja por posición, desde 0, y la primera fila de datos. Con cabecera, el archivo tiene que traer exactamente las columnas del layout, en cualquier orden. Si falta o sobra una, el archivo se rechaza diciendo cuál (CA-015-03); solo puede faltar una columna marcada `opcional`. Sin `hoja`, solo se lee un archivo de una sola hoja |
| `campos[].tipo` | `decimal`, con 2 decimales como máximo: si llega uno con más, la fila queda observada. `fecha`, con el formato de `numero_a_fecha` o de `formato_origen`. Los números del Excel se toman como texto, nunca en coma flotante |
| `campos[].obligatorio` | Una fila con el campo vacío queda observada |
| `campos[].dato_personal` | La columna no entra en el registro original (`raw`) ni en su huella (AP-188, decisión 3) |
| `campos[].opcional` | El archivo puede no traer la columna; si la trae, se lee como las demás. Solo vale con `destino: ignorar`: una columna que se usa no puede faltar, y V3 no deja pasar el pack (AP-412) |
| `campos[].origen_provisional`, `archivo.formato_provisional` | Con un `origen` o un `formato` `POR_CONFIRMAR`, la columna o el formato con que se lee el archivo sintético. Sin ellos, la columna no se lee y un layout sin formato no se puede leer |
| `campos[].tipo: enum` | El valor tiene que ser uno de los del campo canónico: si no, la fila queda observada |
| `unica_por` de un nivel de `matching.yaml` | Los campos que ninguna otra cuenta por cobrar libre puede compartir con el vale para conciliarlo sin una persona. Si otra los comparte, el cruce se propone (AP-542) |
| `con_dato` de un nivel de `matching.yaml` | Los campos que los dos lados tienen que traer para conciliar sin una persona, aunque no coincidan. Si falta alguno, el cruce se propone (AP-542) |
| `tolerancias.fecha_dias` de un nivel de `matching.yaml` | Los días que pueden separar la fecha del vale y la de registro del reporte, antes o después, para conciliar sin una persona. Fuera de ese margen el cruce se propone (AP-402). Sin él, el nivel no mira la fecha. `tolerancias.valor_abs` está en el esquema, pero el motor todavía no lo aplica: el importe se compara al centavo |
| Llaves del cruce | Las de los niveles exactos de `matching.yaml`. Si son de solo dígitos, pierden los ceros a la izquierda, y el valor original queda en `valores_originales` (AP-188). En el reporte de BC, las de todos los liquidadores habilitados |
| `filtros_exclusion` | La fila que cumple una condición no es un voucher: se cuenta por el `id` del filtro. Si la condición no se puede evaluar, por ejemplo porque falta un parámetro, la fila queda observada |
| `derivados` | Se calculan con el evaluador. Uno `POR_CONFIRMAR` no se calcula y el campo queda vacío |
| `archivo.marca_por_archivo` | La marca de todos los registros según el nombre del archivo, cuando el archivo no la trae por fila (AP-188 a) |
| `fuente.archivos_deshabilitados` | Archivos que llegan con la entrega pero no se procesan, por su `patron_nombre` y con su `motivo`; por ejemplo, uno cuyos vales ya trae otro archivo (AP-253). Dentro de un ZIP se anotan en los metadatos del ZIP como `DESHABILITADO`, con su motivo, y no se leen. Si se suben sueltos, se rechazan con ese motivo |
| `cuadre_por_bloque` | Bloques con registro de inicio, detalle y total. El total tiene que ser la suma del detalle en cada campo de `importes`: si no cuadra, se rechaza el archivo (AP-188 b). `tipo_detalle` es un tipo o una lista, si varios son vales (en Diners, `["2", "5"]`; AP-409). Con `sin_rechazados: true`, el total no suma los vales que cumplen `rechazos.condicion` de `calculos.yaml`: se apartan del cuadre y siguen siendo vales (AP-409). Un tipo de registro que no es de inicio, de detalle ni de total se aparta con un aviso (CA-016-04). Opcional, `campo_fecha_pago`: el campo de tipo `fecha` cuya columna, **en el registro de inicio**, trae la fecha de pago del bloque. Se lee con la conversión de esa columna y se guarda en la liquidación como su fecha de pago del liquidador (AP-285). Vacía o en cero, no hay fecha. Si no es una fecha, o si dos bloques de la misma liquidación traen fechas distintas, la liquidación se queda sin ella y la fila del registro de inicio se ve en las filas observadas del archivo. Es solo informativa: no interviene en el cruce, el semáforo ni la exportación |

**Cada fila leída acaba en un solo sitio:** voucher, excluida, apartada u observada. Así, su suma es el total de registros del archivo (CA-016-02). Las apartadas y las observadas quedan en los metadatos del archivo con su línea y su motivo, sin su contenido (AP-189). En una liquidación, una fila observada rechaza el archivo; una apartada, no (AP-541). En el reporte del ERP y en el estado de cuenta, las observadas se dejan fuera y el resto se carga.

Las transformaciones implementadas son `numero_a_fecha` y `trim`. Un layout con otra rechaza sus archivos hasta que se implemente.

## Expresiones

Las condiciones, los derivados, las fórmulas, la condición de rechazo y las columnas calculadas del archivo para BC son expresiones. Las compila el evaluador propio del núcleo, con una gramática cerrada (DEC-009, DEC-061):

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
