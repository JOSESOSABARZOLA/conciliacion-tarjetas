# Puesta en marcha

## Requisitos

| Herramienta | Versión del equipo | Qué la exige | Para qué |
|---|---|---|---|
| Java | 21, distribución Temurin (21.0.13.1+2) | Maven Enforcer en `pom.xml`: Java `[21,22)` | Backend |
| Maven | 3.9 (3.9.16) | Maven Enforcer: Maven `[3.9.0,4)` | Backend |
| Node.js | 24 LTS (24.22.3; mínimo 24.15.0) | `engines` de `package.json`, con `engine-strict=true` en `angular-workspace/.npmrc` | Panel |
| npm | 11.19.1 | `packageManager` de `package.json` (informativo) | Panel |
| Docker con compose | Actual | — | Base de datos local y pruebas con Testcontainers |
| Git | Actual | — | — |
| Gitleaks | La que fije el equipo | — | Buscar secretos antes de cada commit (recomendado) |

Sistema de trabajo del equipo: Linux. Las versiones exactas de las dependencias están en `pom.xml` y en `angular-workspace/package.json` y `package-lock.json`.

**Con otra versión, la construcción falla a propósito:** `mvn` se detiene en la fase `validate` con un mensaje del Enforcer, y `npm ci` termina con `EBADENGINE`.

### Las mismas versiones con mise (opcional)

`mise.toml`, en la raíz, fija Java, Maven y Node.js en las versiones del equipo. Quien use mise ejecuta `mise install` en la raíz y activa mise en su shell. Quien instale las herramientas de otra forma usa las versiones de la tabla; los controles de la construcción son los mismos.

Si el sistema tiene otro Node.js en `/usr/bin` y aparece antes en el `PATH`, la construcción del panel falla por la versión. En ese caso, pon delante las herramientas del proyecto, por ejemplo `eval "$(mise activate bash)"`, y comprueba el resultado con `node -v`.

### Soporte de las versiones (DEC-005)

Confirmado el 29-nov-2026 en las fuentes oficiales.

| Pieza | Versión | Fin del soporte | Fuente |
|---|---|---|---|
| Temurin 21 (LTS) | 21.0.13.1+2 | Al menos septiembre de 2031; siguiente parche, 21.0.14, en enero de 2027 | adoptium.net, hoja de soporte |
| Spring Boot | 4.2.0, el último parche de la 4.2.x | Código abierto hasta el 31-dic-2027; comercial hasta el 31-dic-2028 | spring.io, generaciones del proyecto |
| Angular | 22.3.0 | Activo hasta junio de 2027; soporte a largo plazo hasta junio de 2028 | angular.dev, versiones y lanzamientos |
| Compatibilidad de Angular 22 | Node.js `^24.15.0`, TypeScript `>=6.0.0 <6.1.0`, RxJS `^7.4.0` | — | angular.dev, tabla de compatibilidad |
| Node.js 24 (LTS) | 24.22.3 | 30-abr-2028; en mantenimiento desde el 20-oct-2026 | nodejs.org, calendario de versiones |
| PostgreSQL 18 | Último parche 18.7, que se fija con la imagen de Docker | 14-nov-2030 | postgresql.org, política de versiones |
| Maven 3.9 | 3.9.16 | Una de las dos series con soporte, junto con la 3.10 | maven.apache.org, historial de versiones |

**Componentes del panel: Angular Material y Angular CDK 22.3.0** (DEC-062, AP-193), con licencia MIT y la misma versión que Angular; se actualizan con él. PrimeNG salió del stack: sus versiones 20 a 22 tienen licencia comercial con clave obligatoria.

## Primer día

```bash
git clone <remoto> conciliacion-tarjetas      # cuando exista el remoto
cd conciliacion-tarjetas
cp .env.example .env                           # solo valores locales; nunca credenciales reales
scripts/calidad/verificar-todo.sh              # backend y panel: construye y prueba
```

## Backend

```bash
mvn -B verify                                       # Checkstyle, compila, prueba, empaqueta y comprueba el formato
mvn spotless:apply                                  # formatea el Java (palantir-java-format); hazlo antes de cada commit
mvn -B package -DskipTests                          # construye el .jar ejecutable de conciliacion-api
set -a; . ./.env; set +a                            # carga .env en la terminal: Spring no lo lee solo
export CONCILIACION_PACKS_COMMIT=$(git rev-parse HEAD)   # el commit de config/, que se sella en cada pack
java -Xms512m -Xmx3g -XX:+UseG1GC -jar conciliacion-api/target/conciliacion-api-0.1.0-SNAPSHOT.jar   # arranca; necesita la base de datos (abajo)
```

### Memoria de la JVM en desarrollo (AP-377)

Sin opciones, la JVM toma como máximo el 25 % de la RAM del equipo: unos 2 GB en un equipo de 8 GB. **En desarrollo se arranca con 3 GB de heap máximo** (`-Xmx3g`), 512 MB al inicio (`-Xms512m`; crece según lo necesite) y el recolector G1 escrito de forma explícita, aunque ya es el de omisión.

| Por qué 3 GB | Medido o estimado |
|---|---|
| Cada corrida carga su corte entero: unos 10 MB de heap por cada 1.000 vales. Pico con una sola corrida: 427 MB con 24.000 vales, 969 MB con 72.000 y 1.167 MB con 99.000 | Medido en las pruebas de volumen (documento 14 de rendimiento, VOL-06) |
| Con 2 GB, un corte de 99.000 vales cabe justo y dos de 72.000 a la vez no caben. Con 3 GB caben | Estimado |
| En un equipo de 8 GB también corren PostgreSQL, `ng serve`, el navegador y el editor. Con 4 GB de heap el equipo empezaría a usar swap | Estimado |

- **Con menos de 8 GB de RAM,** deja el valor por omisión o baja a `-Xmx2g`.
- **No añadas `-XX:+HeapDumpOnOutOfMemoryError`** cuando pruebes con archivos reales: el volcado contendría sus datos (C3). Si hiciera falta, el volcado va al almacén restringido fuera del repositorio y se borra al terminar.
- **Es una configuración de desarrollo.** La memoria del despliegue se decide con el dimensionamiento del servidor (OPT-03 del plan de optimización del PROMPT 22.4), no con este valor.
- Más memoria no sustituye a las optimizaciones: si una prueba se queda sin memoria, se informa como hallazgo.

**Pruebas en una terminal con `.env` cargado:** heredan `SPRING_PROFILES_ACTIVE=local`, y CP-SEC012-1, que comprueba que fuera de ese perfil no existe el acceso de prueba, falla con 401. `verificar-todo.sh` quita la variable para el backend; a mano, usa `env -u SPRING_PROFILES_ACTIVE mvn -B verify` (AP-307).

### Packs al arrancar (AP-186)

Después de las migraciones, la aplicación lee `config/` (`CONCILIACION_PACKS_RUTA`). Valida el pack común y el de cada liquidador, y registra cada pack en `bank_packs` con su commit y su huella. Lo audita como `PACK_DESPLEGADO`.

- **Si el pack no cambió, no se escribe nada:** la huella ya está y se reutiliza su fila.
- **Un pack inválido deshabilita solo su banco**, y la aplicación arranca igual (RNF-014). El registro dice el motivo con la regla, el archivo y la ubicación, con un aviso por cada error.
- **También se deshabilita** un pack que repite una versión ya desplegada con otro contenido, porque un cambio del pack sube `pack_version`, y el pack de un banco que no está en el catálogo.
- **Sin la carpeta, un esquema o el pack común, la aplicación no arranca.**
- Cómo se escribe un pack y qué comprueba cada validación: [../packs/como-escribir-un-pack.md](../packs/como-escribir-un-pack.md).

### Recepción de archivos (HU-001 a HU-003; DEC-014)

La ingesta guarda la copia del archivo en el almacén antes de nada, lo registra como `RECIBIDO` y lo valida. Lo audita con `ARCHIVO_INGESTADO`, y después con `ARCHIVO_VALIDADO` o `ARCHIVO_RECHAZADO`.

- **Un archivo idéntico a otro ya recibido no se registra otra vez**: queda auditado como `ARCHIVO_DUPLICADO` y se informa cuál es el original.
- **Uno más grande que `CONCILIACION_ENTRADA_TAMANO` no se guarda**, y queda auditado como `ARCHIVO_DEMASIADO_GRANDE`.
- **El tipo se comprueba por el contenido:** un Excel 97-2003 o un ZIP. Lo demás se rechaza, diga lo que diga su nombre.
- **El reporte de cuentas por cobrar del ERP en `.xlsx`** es un ZIP por dentro: se lee como libro de Excel 2007+ con su layout, sin expandirlo, con la relación de compresión y el tamaño descomprimido acotados por `CONCILIACION_ENTRADA_ZIP_*` (DEC-014, AP-218). Un ZIP que no sea un libro se rechaza.
- **Un ZIP de liquidación se expande:**
  - cada Excel que cumple el patrón de nombre del layout del pack queda como archivo hijo, con su propia huella;
  - las copias en `.txt` se anotan en `metadatos` sin leerlas.
- **Se rechaza el ZIP entero** si supera los límites de `CONCILIACION_ENTRADA_ZIP_*`, si trae otro ZIP, carpetas o nombres con `..`, o si está cifrado o dañado.
- **Si un ZIP trae algún archivo rechazado y otro válido**, la entrega se acepta y se avisa (AP-407). La respuesta de la carga dice en `rechazados` qué archivos no entraron y por qué, y la pantalla los muestra en rojo. El corte también los muestra, en `archivosRechazados`, antes de preparar y de conciliar. Es un aviso: no bloquea ninguna etapa. Se va al anular el archivo rechazado, que además permite volver a cargar el mismo.
- **Para probarla a mano, con la recepción automática:**
  1. Pon `CONCILIACION_RECEPCION_CARPETA=./recepcion-local` en el `.env`.
  2. Crea `recepcion-local/diners/`.
  3. Deja ahí un archivo sintético. Cópialo con un nombre que empiece por punto y renómbralo después, para que no se lea a medio copiar.
  4. En cada revisión, cada `CONCILIACION_RECEPCION_INTERVALO`, se entrega lo nuevo a la ingesta como el usuario `SISTEMA`. La primera revisión es al cumplirse el primer intervalo.
- **Nada se borra ni se mueve en la carpeta.** Lo ya entregado se recuerda en memoria. Tras un reinicio se vuelve a entregar, y la ingesta lo reconoce como repetido.
- **Validar una liquidación es leerla** con el layout de su pack. Se rechaza si no se puede leer, si su cabecera no es la del layout, si un bloque no cuadra o si tiene un vale que no se puede leer, por ejemplo sin fecha (AP-541): ese vale no llegaría a la bandeja y la corrida no cuadraría. En un ZIP se rechaza solo el Excel afectado. Si se valida, se le asegura el corte: la semana de miércoles a martes de su vale más reciente (AP-188). Sus metadatos guardan lo que declara el banco en sus registros de total, para la ecuación de control (AP-191).
- **El total de un bloque no suma los vales rechazados por el liquidador** (AP-409): Diners los lista en el detalle, con su causal, y los deja fuera del total. El cuadre los aparta con la condición de rechazo del pack y guarda su importe en `declarado.rechazados`; la ecuación de control lo añade al total declarado para compararlo con todos los vales. Los registros de tipo 2 y de tipo 5 son vales; otro tipo desconocido se aparta (CA-016-04).
- **El archivo validado espera su corrida**, que lo normaliza (AP-191, decisión 1).
- **Solo datos sintéticos:** ningún archivo real de los bancos entra en esa carpeta ni en el repositorio.

### Reporte de cuentas por cobrar abiertas de BC (HU-011 a HU-013; AP-190)

El reporte llega por carga manual: la subida desde el panel llega con la pieza 8. El canal real sigue por confirmar (P-OCT-02), así que la carpeta de recepción no lo recoge.

- **Validarlo es leerlo** con el layout del pack común (`config/common/layouts/erp-cxc-abiertas.yaml`), con las 25 columnas del reporte real de AX (AP-260): las que el cruce no usa se ignoran, `Num. Autorización3` puede faltar porque hay exportaciones que no la traen (AP-412), y los textos de la transacción y «Aprobado por», que traen datos personales, no se guardan ni en el registro original. Se rechaza si no se puede leer, si su cabecera no es la del layout o si no trae ninguna partida que cargar.
- **Lo que no se carga queda en `metadatos`:**
  - las partidas de perfil `clientes generales`, contadas por el filtro (RB-12). La lista es el parámetro `perfiles_excluidos` de `common.yaml`;
  - las partidas observadas, con su línea y el campo que falla: un campo obligatorio vacío, también el perfil contable, un valor que no se puede transformar, como un importe con más de dos decimales, o un dato en una columna que no tiene título en la cabecera (AP-263). La marca de caja no se lee: no es llave (DIN-19).
- **`IngestaService.cargarReporteErp` lo carga** en `partidas_abiertas_erp` (FLN-04; TRX-12), sin job:
  - por bloques de 1.000 partidas, cada uno en su transacción y todavía no vigentes;
  - con la identidad de negocio `PROVISIONAL-1` de DEC-006 §3 y las llaves sin ceros a la izquierda. Si una identidad se repite en la carga, ninguna de esas partidas entra en el cruce;
  - al terminar, en una transacción: la carga pasa a vigente, las anteriores dejan de serlo y el archivo queda `PROCESADO`. Se audita como `REPORTE_ERP_CARGADO`.
- **Si la carga falla,** el archivo queda `ERROR_PROCESO` y se puede reintentar: lo ya insertado no se duplica. Solo hay una carga a la vez.
- **`banco_id` queda vacío:** el reporte es de todos los bancos, y no está definido cómo se relaciona su cuenta con el banco.

### Anular un archivo (AP-219; AP-321)

`POST /archivos/{id}/anular`, con motivo obligatorio. Lo pueden hacer la analista, la contadora y el administrador, regla provisional hasta Q-65. Un archivo anulado ya no se usa para nada: `AnulacionService` lo retira todo en una transacción, cada parte con su servicio dueño (DEC-057).

- **La ingesta:**
  - anula el archivo y los Excel que salieron de él;
  - retira las partidas del reporte de BC, que dejan de ser vigentes;
  - anula los movimientos del estado de cuenta;
  - lo audita como `ARCHIVO_ANULADO`, con el motivo y lo que retiró.
- **Los vales y las liquidaciones** de una entrega quedan `ANULADA`, y sus errores abiertos, descartados con el motivo. Solo puede haberlos de una preparación que no terminó.
- **Los cruces bancarios propuestos** con un movimiento o una liquidación anulados se rechazan con el motivo.
- **No se anula** lo que ya usó una corrida completada, ni un archivo con un cruce bancario confirmado: responde 409 y no cambia nada.
- **Si se anula el último reporte de BC, no queda ninguno vigente.** El anterior no vuelve, porque está desactualizado: no se concilia hasta cargar otro.
- **El mismo archivo se puede volver a subir** como uno nuevo: la huella solo es única entre los no anulados (V008).

### Corrida de conciliación (HU-019, HU-021, HU-024, HU-026, HU-036, HU-062; AP-191)

`CorridaService.lanzar(banco, corte, usuario)` lanza la corrida de un corte; la llamada desde el panel llega con la pieza 8.

- **Antes de crearla, comprueba** que el corte sea del banco y esté abierto, que tenga liquidaciones validadas y que haya un reporte de BC cargado. Si el reporte se cargó antes del fin del corte, avisa sin impedirla (CA-011-04).
- **Sella** el pack del banco, con su versión, commit y huella, y la última carga del reporte de BC (DEC-006 p. 4). Si ya hay una corrida en ejecución del mismo banco y corte, no se lanza otra (CA-019-04).
- **Insumos validados con un pack anterior** (HC-08; AP-282). Si entre la carga y la corrida se desplegó otra versión del pack, cada insumo que todavía no se normalizó se vuelve a validar con el pack habilitado, sobre la copia guardada. Si pasa, queda sellado con él, y el resultado de la corrida lo avisa. Si no pasa, la corrida no se lanza y el mensaje dice qué archivo es, para anularlo. Un insumo que ya se normalizó con otro pack, en una corrida que falló, también impide lanzarla: sus vales no se vuelven a normalizar. Para terminar ese corte hay que volver a desplegar el pack con que se normalizó.
- **El job `conciliacion`** se lanza en otro hilo al confirmarse la corrida, con los pasos `PREPARAR`, `NORMALIZAR`, `CRUZAR`, `CALCULAR`, `CLASIFICAR` y `CONTROLAR`. Escribe en bloques de `CONCILIACION_CORRIDA_BLOQUE` vales, cada uno en su transacción, a través de los dueños de cada tabla (DEC-057). Repetir un paso no duplica nada.
- **Qué hace:**
  - normaliza los insumos; el pack de Diners marca como rechazo el vale con causal en `EUUCVL` (AP-260);
  - aparta los rechazos, que quedan `RECHAZADA` con el error `RECHAZO_BANCO`;
  - cruza contra las cuentas por cobrar de la carga sellada, de todos los bancos, por los niveles de `matching.yaml` y en su orden (AP-261). Cada nivel busca solo lo que el anterior no cruzó:
    - **nivel `vale-cxc`** (lote, vale y autorización): un vale con una sola partida de su mismo valor y de su misma fecha queda `CONCILIADA`. Si la fecha es otra, o falta en el reporte, el cruce queda propuesto y lo confirma una persona (AP-402). Los días que se admiten los dice el pack en `tolerancias.fecha_dias`, hoy 0; un nivel sin ese dato no mira la fecha;
    - **nivel `vale-cxc-por-fecha`** (lote, vale, total del vale y fecha): para el vale cuya autorización no coincide. Desde AP-542 queda `CONCILIADA` sin una persona, entra en el archivo para el ERP y se ve en «Conciliados con observación» de los cruces, con el motivo (`ObservacionDelCruce`). Queda propuesto, `PROPUESTA_DEBIL`, si otra cuenta por cobrar libre tiene su lote y su vale (`unica_por`) o si falta la autorización (`con_dato`);
    - un vale con candidatas en un nivel no baja al siguiente. Con varias partidas, con una repetida en el reporte o con una compartida con otro vale, queda `COLISION`; con otro valor, `DIF_VALOR_CENTAVOS`. **Salvo** si tiene varias, ninguna compartida con otro vale, y solo una con su importe que no se repite en el reporte: esa se propone, como cruce débil, y el vale queda `PROPUESTA_DEBIL` (AP-266). El que no encuentra partida en ningún nivel queda `SIN_REGISTRO`. Esos tres quedan `NO_CUADRADA`;
  - guarda la comisión, el IVA y la renta que trae el archivo, sin ninguna tasa, y cuenta los vales que no cumplen DIN-14;
  - calcula la ecuación de control con lo que declara el banco y guarda cada término en `corridas.resultados` (DEC-007). Una corrida que no cuadra se completa, pero queda marcada y no podrá exportarse (CA-024-02).
- **Si un paso falla,** la corrida queda `FALLIDA` y sus insumos `ERROR_PROCESO`, y otra corrida del corte los retoma con el mismo resultado. Al arrancar, una corrida que quedó en ejecución pasa a `FALLIDA`.
- **Si falla la base** (HV-07, HV-08; AP-343):
  - si se pierde la conexión, el motivo del fallo lo dice, con el paso, sin el texto del error;
  - si la base deja de responder, la consulta falla a los `CONCILIACION_BASE_ESPERA_MAXIMA` segundos;
  - el fallo se registra en cuanto la base vuelve: se reintenta cada 15 s durante una hora como máximo. Así la corrida no bloquea su corte hasta un reinicio.
- **Pendiente:** los pendientes legítimos, la cancelación y la reanudación.

### Cruces propuestos (HU-020; AP-264)

Un vale que cruza por un nivel con confirmación, cuya fecha no es la del reporte (AP-402), cuya colisión se resuelve por el importe (AP-266) o cuya autorización no coincide y deja dudas (AP-542), queda `PROPUESTA_DEBIL`, con su cruce `PROPUESTO`. Los tres últimos se guardan `DEBIL` aunque su nivel no lo sea, así que la base exige que los confirme una persona. La pantalla dice por qué espera cada uno, con los días que separan las fechas; el de la colisión no lo ofrece en la confirmación en bloque. Cada cruce trae `porImporte`, que lo dice el backend, y `otrasDelLoteYVoucher`: las otras cuentas por cobrar de la carga de su corrida con el lote y el voucher del vale, hasta 10, con lo que no coincide con el vale y si ya están cruzadas con otro (contrato 0.24.0-borrador, AP-312). La pantalla las lista debajo de la comparación para que la persona vea, por ejemplo, la de otro importe antes de decidir; no se pueden elegir si no son candidatas. Lo resuelve una persona en el panel, en **Corte → Cruces por confirmar** (`/cortes/<corte>/cruces-propuestos`), o por la API (`OPA-030` a `OPA-034`):

- **Confirmar:** el cruce queda `CONFIRMADO`, con quién y cuándo, y el vale `CONCILIADA`. De dos confirmaciones a la vez, una sola tiene efecto; la otra recibe `TRANSICION_INVALIDA`.
- **Elegir otra candidata:** las candidatas son las cuentas por cobrar libres de la carga sellada con el lote, el voucher y el valor del vale. La propuesta queda `RECHAZADO` y el vale cruzado con la elegida, en un cruce `MANUAL` con la regla `eleccion-de-candidata`.
- **Rechazar:** pide el motivo. El cruce queda `RECHAZADO`, el vale `NO_CUADRADA` y vuelve a la bandeja de errores con el motivo `OTRO`. Ese par no se vuelve a proponer, ni en otra corrida ni en un reproceso.
- **Conciliados con observación** (AP-542): los que el motor concilió con otra autorización, con `estado=OBSERVADO` y su motivo en `observacion`. Solo se miran: ya están conciliados y ninguna operación los deshace.
- **Confirmar en bloque:** solo las propuestas sin candidatas alternas. Si alguna las tiene, no se confirma ninguna (`LOTE_CON_CANDIDATOS_ALTERNOS`).

Ninguna de estas acciones cambia los datos del vale ni los de la cuenta por cobrar (AP-262): solo queda la decisión, en `matches` y en la auditoría (`MATCH_CONFIRMADO`, `MATCH_RECHAZADO`). Solo quien opera puede confirmar o rechazar; quien consulta ve la lista.

**Todavía no se puede** elegir una candidata para un vale en `COLISION`: una colisión es un error de la bandeja, no un cruce propuesto. Desde AP-266 solo quedan en colisión los vales sin una única candidata de su importe.

### Rastro de un error (HU-040, HU-051; AP-276)

Cada fila de la bandeja tiene **Ver rastro** (`GET /api/v1/errores/{id}/rastro`, OPA-081), que lo ven todos los roles que consultan:

- **de dónde viene el vale:** archivo, entrega (el ZIP), fila, liquidación y el registro tal como llegó (`transacciones_canonicas.raw`), columna por columna con el campo del motor;
- **con qué lo buscó el motor:** la última corrida que lo clasificó (la del último reproceso o la que lo abrió), su carga de AX y los niveles del pack sellado;
- **qué encontró:** las candidatas guardadas con el error y, en un `SIN_REGISTRO`, hasta 10 cuentas por cobrar **parecidas** de la misma carga, con su lote y su voucher (D-T1); de cada una, lo que no coincide y si ya está cruzada con otro vale;
- **su historia:** la apertura, la auditoría del error (investigación, reprocesos, descarte), los cruces propuestos que una persona rechazó y el cruce que lo resolvió.

**La causa de un «Sin registro» (AP-405).** En un error `SIN_REGISTRO` abierto o en investigación, la bandeja y el rastro dicen por qué no cruzó: `VALE_DISTINTO`, `VALOR_DISTINTO`, `SOLO_FECHA`, `COBRO_DIVIDIDO`, `AMBIGUO` o `SIN_REGISTRO_AX`.

- La decide `ClasificadorDeRechazos`, la misma regla del archivo de rechazados del banco (AP-401). Compara el vale con las cuentas por cobrar de la última conciliación completada que no tienen un cruce, ni propuesto ni confirmado. Los reportes cargados después cuentan cuando se reprocesa.
- Se calcula al consultar (`CausaDeErrorQueryService`) y solo informa: `motivo` sigue siendo `SIN_REGISTRO`, y el Excel de errores no cambia.
- Si AX tiene el número de vale donde va la autorización, y al revés, el diagnóstico lo dice con el asiento y los datos que hay que poner. Solo lo busca entre los registros con el mismo lote, valor y fecha.
- El rastro empieza con una tabla del vale y hasta 10 registros de AX, con lo que no coincide resaltado (`comparacion`). La tarjeta del motivo cuenta los errores de cada causa.

El modelo de lectura es `RastroDeErrorRepository`, en el área de errores, que lee sin escribir las tablas de otras áreas, como el de los cruces propuestos.

El **Excel de errores** del corte (`/cortes/{id}/exportables/errores.xlsx`) añade fecha del vale, liquidación, archivo, fila, candidatas (asiento e importe), corrida, abierto el, reprocesos y última acción.

### Detalle de un voucher (HU-051; AP-302)

SCR-007 es una página, `/cortes/{corteId}/vouchers/{transaccionId}`, que se abre con **Ver detalle** desde el corte y con **Ver voucher** desde la bandeja. Lee `GET /api/v1/transacciones/{id}` (OPA-086), que ven los cuatro roles; OPA-022 da el `transaccionId` de cada vale.

- **Vale y cuenta por cobrar (AP-306):** va primero, bajo el resumen del voucher. Es el cruce vivo (propuesto o confirmado) en una tabla que pone el vale y su cuenta por cobrar lado a lado. Arriba van las llaves de la regla, en el orden del pack y marcadas como «Llave»; después, los demás datos y el asiento.
  - Cada fila dice «Coincide» o «No coincide» según `noCoinciden`, que compara los datos normalizados (`DatosDelCruce`, la misma comparación del rastro de un error). La cuenta por cobrar se muestra como está en el ERP, así que un dato que coincide puede verse distinto.
  - Las llaves (`llaves`) salen de los niveles del pack con que se leyó el vale, con los nombres del contrato: `valor_total` es `valor` y `fecha_vale` es `fecha`. Van vacías en un cruce manual, o si el pack con que se leyó el vale ya no está desplegado o no tiene esa regla.
  - Si el cruce está propuesto, un aviso lo explica y lleva a **Cruces por confirmar** del corte.
  - Debajo, la regla, la corrida, el estado, la diferencia de valor y quién lo confirmó y cuándo.
- **Datos:** cada campo que una transformación del pack cambió, con su valor original (`transacciones_canonicas.valores_originales`) y el que quedó en la columna del vale; la reclasificación de la marca o del liquidador; y el registro tal como llegó, con el mismo método que el rastro (`RastroDeErrorQueryService.comoLlego`).
- **Cálculos:** los vigentes del vale, con la versión del pack de la corrida que los hizo.
- **Historia:** el error abierto o el último (con **Ir al error**, que abre la bandeja con `?rastro={errorId}`), el sobrante, el documento del ERP y los hechos en orden: la recepción, los errores con su auditoría, los cruces (propuestos, confirmados, rechazados o deshechos) y el sobrante con la suya.

El modelo de lectura es `DetalleDeVoucherRepository`, en el área de vouchers. No calcula nada. **Todavía no:** el valor acreditado (POR_CONFIRMAR), «Ver en auditoría» (RIP-06, con SCR-017 en el H4) ni el voucher anterior y el siguiente.

**Volver a la lista (AP-305).** La lista de vouchers del corte guarda sus filtros, su orden, su tamaño y su página en la dirección, con los nombres de OPA-022: `/cortes/7?estado=CONCILIADA,NO_CUADRADA&marca=DINERS&q=4512&sort=lote,asc&size=100&page=2`. Solo escribe lo que difiere del valor por omisión, y reemplaza la entrada del historial en lugar de añadir otra. Al abrir el corte, la lee como dato no confiable (`features/corte/lista-en-la-direccion.ts`): ignora lo que no reconoce y, si la página ya no existe, muestra la última.

- **Ver detalle** guarda la dirección de la lista en el estado de la navegación (`volverA`). **Volver al corte** la usa si es de ese mismo corte; si no, va al corte sin filtros.
- Al volver así, el foco va al **Ver detalle** del voucher visto (`enfocar`).
- Con Atrás del navegador, la lista vuelve con su página y sus filtros, pero la vista empieza arriba del corte.

### Filas observadas y reporte para el liquidador (HU-015, HU-052; AP-276)

- **Filas observadas de un archivo** (`GET /api/v1/archivos/{id}/filas-observadas`, OPA-082), en el detalle de cada archivo recibido: la línea y el motivo vienen de los metadatos; el contenido se lee del archivo original guardado (`LecturaDeExcel.filas`), sin las columnas que el layout marca con `dato_personal` (PM-08). Hasta 500 filas, con el total.
- **Filas para revisar de un archivo rechazado** (AP-541), en la misma operación y el mismo detalle: las filas ilegibles; en un bloque que no cuadra, los vales que no cumplen las fórmulas del pack (`registros.por_revisar`), y las fórmulas y celdas con error, hasta 500 celdas. El motivo dice las líneas del bloque y la diferencia. Si ningún vale se ve mal por separado, también lo dice: tiene que revisarlo el liquidador. El archivo rechazado no se sella con el pack: el que se usó para leerlo queda en `metadatos.pack_de_lectura`.
- **Presentación de los tres reportes de la pantalla del corte** (AP-396): el resumen de la corrida (OPA-020), los vales (OPA-023) y el reporte para el liquidador (OPA-083) escriben los importes y los conteos como números, dejan fijo el encabezado, ajustan el ancho de cada columna y usan las palabras del panel en lugar de los códigos (`EnPalabras`). Las listas llevan filtros, y las de importes, una última fila «Total», que es un valor y no una fórmula. Cada hoja lo pide con `LibroDeSalida.Presentacion`; los demás Excel no cambian. El sello de la corrida y las huellas de los insumos van en la hoja «Datos técnicos» del resumen.
- **Diseño del libro de cuadre** (AP-400): cada hoja lleva un `Diseno` con los colores del panel: título, encabezado fijo, filtros, cebra, total destacado, anchos e impresión a una página de ancho. Los tonos se deciden en Java con el resultado, el semáforo o el importe, y se escriben fijos: ninguna celda lleva fórmulas ni formato condicional. Una hoja sin `Diseno`, como las de los exportables, sale igual que siempre.
- **Reporte para el liquidador** (`GET /api/v1/cortes/{id}/reporte-banco.xlsx`, OPA-083), con el enlace «Reporte para el liquidador» del corte, solo para los roles que operan (D-T2). Cinco hojas: el corte; los vales rechazados, con su causal; las filas observadas o apartadas de sus archivos; sus archivos rechazados recibidos en los 7 días siguientes al cierre del corte (provisional, porque un archivo rechazado no tiene corte; no entran los que el pack deshabilita); y las liquidaciones con la acreditación con diferencia («Con diferencia» o, si una persona la aceptó, «Aceptada con diferencia») o sin acreditación, también cuando se rechazó su único crédito (AP-277). **Solo datos del liquidador:** ni asientos, ni perfiles, ni cuentas, ni los errores internos (D-T3). Se genera al momento y no se guarda; la descarga queda en la auditoría como `EXPORTABLE_DESCARGADO` sobre la tabla `cortes` (D-T4).
- **Plantilla de apoyo** (`GET /api/v1/cortes/{id}/plantilla.xlsx`, OPA-090; AP-403), con el enlace «Plantilla (Excel)» del estado de cuenta, solo para los roles que operan. Es la que la analista prepara a mano para el robot, ya llena: una hoja `Plantilla` con las mismas 13 columnas, las dos filas de títulos tal como están en su archivo y el filtro en la segunda (`HojaDePlantilla`). El cruce con las cuentas por cobrar no la usa.
  - **Cuándo:** el corte está preparado, hay un estado de cuenta con créditos en sus fechas (AP-411) y ninguna liquidación espera una decisión. Si no, responde `409` con el motivo (`TRANSICION_INVALIDA` o `BANCO_PENDIENTE`). Se genera al momento, no se guarda y la descarga queda en la auditoría.
  - **Qué vales lleva:** los de las liquidaciones pagadas, también los que no cumplen las fórmulas. Quedan fuera los anulados, los rechazados por el liquidador y los que esperan al banco.
  - **Dos columnas con cuidado:** la primera `COMISION` lleva la autorización, como en el original, y `FECHA DE PAGO` es la del estado de cuenta.
- **Lo que no se concilió con las cuentas por cobrar** (AP-401), en la pantalla del corte, solo para los roles que operan: `GET /api/v1/cortes/{id}/rechazados-banco.xlsx` (OPA-088, `Rechazados_Banco_<corrida>.xlsx`, botón «Vales sin conciliar») y `GET /api/v1/cortes/{id}/pendientes-ax.xlsx` (OPA-089, `FuncionesAx_Con_Error_<corrida>.xlsx`, botón «Funciones AX: con error»).
  - **Cuándo:** la última corrida del corte es una conciliación terminada bien y no quedan cruces propuestos por decidir. Si no, responden `409` con el motivo. Se generan al momento, no se archivan y la descarga queda en la auditoría.
  - **La causa** la decide `ClasificadorDeRechazos` después del cruce, solo entre lo que quedó sin conciliar en los dos lados; vale la primera: `RECHAZO_LIQUIDADOR`, `FORMULA_INCUMPLIDA`, `AMBIGUO`, `SOLO_FECHA`, `COBRO_DIVIDIDO`, `VALOR_DISTINTO`, `VALE_DISTINTO`, `SIN_REGISTRO_AX`. No cambia ningún resultado. Una cuenta por cobrar lleva la causa del vale que le corresponde o `SIN_REGISTRO_BANCO`.
  - **El `Resumen`** lleva la cantidad y la suma por causa, los vales en espera del banco, que no son rechazados, y tres controles. Si uno no cuadra, el archivo sale, el resumen dice `NO CUADRA` y el registro lleva una línea `ALERTA`.
  - **Datos personales:** `textoTransicion`, `textoTransaccion2` y `aprobadoPor` salen con su contenido porque los usa la analista. Se leen del reporte original en cada descarga (`TextosDelReporteQueryService`); siguen sin guardarse en la base ni en el registro.
- **Lo que sí se concilió con las cuentas por cobrar** (AP-492), con el botón «Funciones AX: procesados», para los mismos roles, en los mismos casos y con los mismos textos del original: `GET /api/v1/cortes/{id}/procesados-ax.xlsx` (OPA-091, `FuncionesAx_Procesados_<corrida>.xlsx`).
  - **Qué lleva:** una fila por cuenta por cobrar con un cruce confirmado con un vale del corte, en el orden del archivo de AX, con las 17 columnas de la pestaña «Funciones AX» del robot. `notaCredito` lleva los 5 dígitos de la liquidación, como texto; `estadoConciliacion`, `FIN`; `novedadesConciliacion`, el lote y el vale del banco y la regla del cruce.
  - **El `Resumen`** lleva la cantidad y la suma por regla, y un control: los vales conciliados del corte son los del archivo. Si no cuadra, lo dice igual que los anteriores.
- **Asiento de cobro** (AP-494), con el botón «Asiento de cobro», para los mismos roles y en los mismos casos: `GET /api/v1/cortes/{id}/asiento-cobro.xlsx` (OPA-092, `Asiento_Cobro_<corrida>.xlsx`), con la plantilla de la analista. Responde además `409` `BANCO_PENDIENTE` si el corte no tiene pagos confirmados en el estado de cuenta.
  - **Débito:** una línea por pago confirmado (`Monto`, y `Documento` como referencia de pago) y una con la comisión, el total «Suma de EUT8VL» de la hoja `Estado de cuenta` del libro de cuadre (AP-495). **Crédito:** los vales conciliados y, con el texto terminado en `Err`, los que pagó el banco y no se conciliaron. Los rechazados por el liquidador quedan fuera, así que `Err` puede sumar menos que `Rechazados_Banco`. La última línea va sin importe.
  - **Fechas:** el texto lleva la del vale más reciente de los que pagó el banco; `FECHA`, el día en que se genera.
  - **Cuentas, departamentos y textos:** `asiento_cobro` en `contabilizacion.yaml` del pack.
  - **Si el débito y el crédito no suman lo mismo**, por ejemplo por un pago aceptado con diferencia o porque el corte trae retenciones de IVA o de renta, que no tienen línea, el archivo sale igual, dice `NO CUADRA` y el registro lleva una línea `ALERTA`. La hoja `Resumen` muestra lo que compone cada importe.

### Estado de cuenta: tolerancia cero y semáforo (HU-041; AP-226, AP-277)

- **Tolerancia cero:** el pago del banco se compara, por liquidación, con lo que se debía pagar (`ValorDepositado`), al centavo. Ninguna diferencia se acepta sola.
- **Cruzar** (OPA-075) propone el único crédito con los 5 dígitos de la liquidación, con el mismo monto (regla `liquidacion-5-digitos-y-monto`) o con otro (`liquidacion-5-digitos-con-otro-monto`). No propone si lo que se debía pagar no es mayor que cero.
- **Confirmar** (OPA-077) un cruce con diferencia exige `justificacion` (`422` `JUSTIFICACION_OBLIGATORIA`). La liquidación queda `CONFIRMADA_CON_DIFERENCIA`, y la diferencia y la justificación van al contexto de `CRUCE_BANCARIO_CONFIRMADO` en la auditoría. **No genera asiento contable:** a qué cuenta iría la diferencia sigue sin definir.
- **Semáforo** (`LineaDeLiquidacion.semaforo()`), calculado en el backend:

  | Color | Cuándo |
  |---|---|
  | `VERDE` | Cuadra, o una persona aceptó la diferencia |
  | `AMARILLO` | Hay que decidir: propuesta con otro monto, o varias acreditaciones posibles |
  | `ROJO` | Sin acreditación, o se rechazó la única posible |
  | `GRIS` | Pendiente legítimo de fin de mes |

  El panel lo muestra en una columna, cuenta cuántas liquidaciones hay de cada color y permite filtrar por color. En la fila amarilla ofrece «Aceptar con diferencia» y «No es este pago». Elegir entre varias acreditaciones posibles queda para después: no hay operación.
- **Fecha de pago** (`LineaDeLiquidacion.fechaDePago()`; AP-285): la de la acreditación confirmada (`fecha_pago_real`, origen `ESTADO_DE_CUENTA`) y, si no la hay, la que declara el liquidador en el registro de inicio de su bloque (`fecha_pago_teorica`, origen `LIQUIDADOR`). Se guarda en el paso `NORMALIZAR` de la corrida, con el `campo_fecha_pago` del cuadre por bloque del pack; en Diners, `EUOENU` del registro 1. Solo informativa: no interviene en el cruce, el resultado, el semáforo, DIN-18 ni la exportación. El panel la muestra en la columna «Fecha de pago» con su origen.

### Archivo de cuentas por cobrar para BC (HU-043; AP-192)

`ExportacionService.generar` genera el archivo de un corte; la llamada desde el panel llega con la pieza 8. `ExportacionService.descargar` lo entrega: la descarga es el canal interino hacia BC (PDA-11).

- **Antes de generarlo, comprueba** que el corte esté abierto, que no haya una corrida en ejecución y que la última completada cuadre (CA-024-02). Si quedan errores abiertos, hay que confirmar la exportación parcial.
- **Entran los vouchers conciliados que todavía no se exportaron** (RB-32), una línea por voucher, con la plantilla `cxc` del pack. En Diners tiene la forma del archivo que entregó VERIS (AP-260): una cabecera y 15 columnas separadas por `|`, de las que solo van pobladas cuenta, fecha, valor, lote, voucher y asiento; las otras 9 se declaran vacías con la constante `''`. Punto decimal y siempre dos decimales, fecha en DD/MM/AAAA, UTF-8 sin BOM y salto de línea `\n`. Si el ERP quiere la cabecera o no lo dice Q-116, y se cambia en el pack con `formato_csv.cabecera`: el contrato con BC sigue siendo provisional (G-16).
- **De dónde sale cada columna:** lote, voucher y asiento, de la cuenta por cobrar del cruce, como están en BC, con sus ceros a la izquierda. La cuenta, de la cuenta del liquidador de esa partida, y el valor, del total del vale: las dos, confirmadas con el archivo real (AP-260). La fecha es la contable que se elige, la misma en todas las líneas (CA-043-03).
- **Se relee antes de registrarlo** (VF-37): la misma cabecera, si la lleva, las mismas líneas y el mismo total. Después se guarda en el almacén con su huella, se registran la exportación y cada línea, los vouchers pasan a `EXPORTADA` y se audita `EXPORT_GENERADA`. Un voucher no puede estar en dos archivos (CA-043-04).
- **La descarga** comprueba que el archivo guardado sigue teniendo su huella y audita `CSV_DESCARGADO` antes de entregarlo.

### Datos sintéticos (TSK-040)

`scripts/datos/generar-sinteticos.sh` genera una semana sintética de Diners para las pruebas funcionales. Toma las columnas de los layouts de `config/` y no escribe nada si un pack no es válido.

```bash
scripts/datos/generar-sinteticos.sh --salida ./sinteticos-local --corte 2026-11-24   # un martes (DIN-01)
scripts/datos/generar-sinteticos.sh --help                                          # qué escribe cada archivo
```

- **La entrega**, en `recepcion/diners/`: un ZIP con los tres Excel, como llegan por el SFTP, sin las copias en TXT. Con `CONCILIACION_RECEPCION_CARPETA=./sinteticos-local/recepcion`, la recepción automática la recoge.
- **La variante descuadrada**, en `variantes/diners/`: otra semana con un bloque descuadrado en un centavo. Para probarla, se copia a mano a la carpeta de recepción.
- **El reporte de BC**, en `reporte-bc/`, en `.xlsx` como el de AX. Usa las columnas del layout común y, donde el layout dice `POR_CONFIRMAR`, su `origen_provisional`, con las cabeceras del reporte de AX (AP-218).
- **El estado de cuenta**, en `estado-cuenta/`, en `.xlsx`, con las ocho columnas del layout del pack común, confirmado con el estado de cuenta real (Fecha, Codigo, Concepto, Tipo, Documento, Oficina, Monto y Saldo; AP-226, AP-233, AP-278). Se carga como estado de cuenta, eligiendo el banco receptor (la cuenta sintética del perfil `local`), y se cruza desde el corte.
- **El manifiesto `casos-<corte>.md`:** cada vale y cada partida, con su caso y su resultado esperado, y qué se espera de cada liquidación al cruzar el estado de cuenta. Los resultados esperados son provisionales hasta la corrida.
- **Con los mismos argumentos salen los mismos bytes**, y lo que ya está igual no se reescribe. Volver a dejar la misma entrega en la carpeta sirve para probar los repetidos.
- **Todo es inventado:** el nombre del titular va vacío, las tarjetas usan el BIN 999999 y la comisión del 4,50 % no es la de ningún contrato. Lo probado con estos datos queda `pendiente-validar-con-real`.

### Datos sintéticos de volumen (PROMPT 22.2)

`scripts/datos/generar-volumen.sh` genera una entrega de Diners y su reporte de BC del tamaño que se pida, para las pruebas de volumen. Solo escribe en disco, en `./volumen-local` por omisión, y no toca ninguna base de datos.

```bash
scripts/datos/generar-volumen.sh --escenario VALIDO --filas 25000   # un escenario y un tamaño
scripts/datos/generar-volumen.sh --escenario todos --filas 10000     # los seis escenarios
scripts/datos/generar-volumen.sh --help                             # opciones y salida
```

- **El tamaño** son las filas de datos del reporte, sin la cabecera, con un mínimo de 3.000. La entrega lleva el múltiplo de 3.000 vales más cercano por debajo, y dos de cada tres vales tienen su partida.
- **Los escenarios:**
  - `VALIDO`;
  - `REPETIDAS`: una de cada diez partidas de vales, repetida con otro asiento;
  - `DESCUADRADO`: el primer bloque de cada Excel, un centavo por encima;
  - `SIN_COLUMNA`: el reporte sin la columna del voucher;
  - `EN_EL_LIMITE` y `SOBRE_EL_LIMITE`: el reporte en el límite de filas, y una por encima.
- **El manifiesto `manifiesto.md`** de cada carpeta dice qué trae el escenario, lo que se espera según la regla que cita y el tamaño de cada archivo. Si un archivo supera el tamaño máximo, también lo avisa. Lo esperado lo confirma la medición.
- **Los límites** con que se generan son los de `.env.example` (`CONCILIACION_ENTRADA_FILAS` y `CONCILIACION_ENTRADA_TAMANO`), y se cambian con `--limite-filas` y `--tamano-maximo`. Un reporte de más de 65.535 filas de datos se rechaza con la configuración actual.
- **Todo es inventado**, como en TSK-040. Lo probado con estos datos queda `pendiente-validar-con-real`.

### Base de datos (DEC-013)

- **La aplicación necesita PostgreSQL 18** con la base, los roles `conciliacion_owner`, `conciliacion_app` y `conciliacion_lectura`, y el esquema `conciliacion` del dueño. Eso lo crea quien administra la base de datos, no una migración (DEC-013 §2.2).
- **Al arrancar, Flyway aplica las migraciones pendientes** de `conciliacion-api/src/main/resources/db/migration/` con el rol dueño (`SPRING_FLYWAY_USER`). Después, la aplicación trabaja con su propio rol, que no borra datos de negocio ni crea objetos.
- **Migraciones:** `V001` a `V004` son el modelo validado (TSK-022) y `V005`, el script oficial de Spring Batch sin cambios. `R__catalogos.sql` tiene las semillas y se vuelve a aplicar cada vez que cambia. Cada archivo dice cómo se revierte.
- **Una migración aplicada nunca se edita:** se corrige con otra. Escribir o cambiar una migración necesita la aprobación del líder técnico, y revertirla en un ambiente compartido es N3.
- **Listas de ids que crecen con el volumen** (vales, cruces, cuentas por cobrar, movimientos, errores): se envían como un solo parámetro `bigint[]`, con `ListaDeIds.comoArreglo` y `columna = ANY(CAST(:ids AS bigint[]))`. `IN (:ids)` envía un parámetro por id y PostgreSQL no admite más de 65.535 por sentencia: la corrida de un corte más grande fallaba (REN-20). Las listas cortas, como las de archivos, liquidaciones o estados, pueden seguir con `IN`.
### Base de datos local con compose

`docker/compose.local.yaml` levanta PostgreSQL 18.7 con los roles y el esquema, solo en `127.0.0.1` y con los datos en el volumen `conciliacion-pgdata`. Lee el mismo `.env` que la aplicación: las claves de los roles son las de `SPRING_DATASOURCE_PASSWORD` y `SPRING_FLYWAY_PASSWORD`, y el puerto, `LOCAL_POSTGRES_PUERTO`, que debe coincidir con el de `SPRING_DATASOURCE_URL`.

```bash
docker compose -f docker/compose.local.yaml --env-file .env up -d --wait   # arranca y espera a que esté lista
docker compose -f docker/compose.local.yaml --env-file .env ps             # estado
docker compose -f docker/compose.local.yaml --env-file .env stop           # la detiene; los datos se conservan
```

- La primera vez tarda alrededor de un minuto: crea la base, y después los roles y el esquema. Las tablas las crea la aplicación al arrancar.
- **Las claves de los roles se fijan al crear el volumen.** Si cambias las del `.env` después, la aplicación ya no entra. Vuelve a poner las anteriores o empieza con una base vacía.
- **Empezar con una base vacía borra todos los datos locales:** `docker compose -f docker/compose.local.yaml --env-file .env down --volumes`. Solo afecta a esta máquina.

- **Las pruebas de integración** (`@Tag("integracion")`) levantan su propio PostgreSQL 18.7 con Testcontainers. Necesitan Docker; la primera vez descargan la imagen. Crean los roles con claves aleatorias, que solo viven con el contenedor.

La aplicación no arranca sin `SPRING_PROFILES_ACTIVE` (exactamente uno de `local`, `staging` o `prod`) ni sin sus variables obligatorias, y el mensaje dice cuál falta ([../configuracion/variables.md](../configuracion/variables.md)). Las pruebas no necesitan nada de eso: cada una declara lo que usa.

`mvn -B verify` falla:
- en `validate`, si Checkstyle encuentra algo prohibido por R-09: `double` o `float`, `Date` o `Calendar`, o `System.out`;
- en el núcleo, si la cobertura de `calculation`, `matching` o `control` queda por debajo del 90 % de instrucciones o de ramas en alguno de esos paquetes (DEC-033);
- al final, si algún archivo no está formateado.

Las reglas y cómo pedir una excepción están en [../arquitectura/reglas.md](../arquitectura/reglas.md).

### Cobertura (DEC-032, DEC-033)

| Qué | Dónde se ve | ¿Bloquea? |
|---|---|---|
| Paquetes `calculation`, `matching` y `control` del núcleo, y sus subpaquetes | `conciliacion-core/target/site/jacoco/index.html`; el mensaje de `mvn` dice el paquete, el contador y el valor | Sí: 90 % de instrucciones y de ramas en cada paquete |
| Resto del backend | `<módulo>/target/site/jacoco/index.html` | No, hasta el cierre del Hito 2 |
| Panel | `angular-workspace/coverage/panel/index.html`, tras `npx ng test --watch=false --coverage` | No, hasta el cierre del Hito 2 |

- No hay exclusiones; cualquier exclusión la aprueba el líder técnico.
- Cada ejecución mide de cero, así que no hace falta `mvn clean` para que el resultado sea fiable.
- `CoberturaDelNucleoTest` existe para que el núcleo siempre tenga datos de cobertura: sin ninguna prueba, JaCoCo se saltaría la comprobación sin fallar. No se borra.
- Un módulo sin pruebas, como hoy `conciliacion-batch`, no genera informe.

### API del panel (TSK-055; AP-192)

Contrato `0.4.0-borrador`. Las operaciones que usa el panel mínimo son las siguientes:

| Operación | Qué hace |
|---|---|
| `POST /auth/login` y `POST /auth/logout` | Acceso de prueba: **solo con el perfil `local`**, con el correo de un usuario activo y sin contraseña. Fuera de `local` responde 404. Al arrancar en `local` se crea el analista sintético `analista@sintetico.invalid`. `SISTEMA` no abre sesión (SEC-015) |
| `GET /me`, `GET /bancos` | Usuario de la sesión y catálogo de bancos |
| `POST /archivos` | Carga manual: recibe, valida en la misma petición y, si es el reporte del ERP (`PARTIDAS_ABIERTAS_ERP`, sin `bancoId`), lo carga. Repetido o rechazado responden 200 con su resultado |
| `GET /cortes?bancoId=` | Cortes del banco, con sus insumos por conciliar y su última corrida |
| `POST /corridas`, `GET /corridas/{id}` | Lanzar la corrida (202) y consultar su estado y su ecuación término a término |
| `GET /cortes/{id}/errores/resumen`, `GET /cortes/{id}/errores` | Errores por motivo y su bandeja, por páginas de hasta 500 |
| `POST /exportaciones`, `GET /exportaciones/{id}/archivo` | Generar el archivo para el ERP y descargarlo |

**Seguridad (DEC-020 a DEC-022):**

- **Sesión:** en el servidor, en la cookie `SESION` (`HttpOnly`, `Secure` y `SameSite=Strict`). Se renueva al iniciarla y se invalida al cerrarla. El vencimiento por inactividad y total sigue pendiente (Q-82): rige el de Spring Boot.
- **Token antifalsificación:** el panel lo lee en la cookie `XSRF-TOKEN` y lo manda en la cabecera `X-XSRF-TOKEN` en toda acción que cambia datos.
- **Permisos:** el auditor consulta; analista, contadora y administrador también operan. Lo demás se niega.

**Errores:** con el modelo aprobado (`application/problem+json`, con `codigo`, `quePaso` y `requestId`). Toda respuesta lleva `X-Request-Id`.

**Pendiente:** springdoc y la prueba de contrato, que compara lo publicado con el YAML.

## Panel

```bash
cd angular-workspace
npm ci                                  # instala exactamente lo del archivo de bloqueo
npx ng serve                            # servidor de desarrollo, con proxy de /api hacia localhost:8080
npx ng lint                             # reglas del panel (R-10, prefijo conc, accesibilidad de plantillas)
npx ng build --configuration production
npx ng test --watch=false --coverage    # pruebas unitarias (Vitest) con su informe de cobertura
npm run e2e                             # pruebas de punta a punta (Playwright), con datos sintéticos
```

### Pruebas de punta a punta (Playwright; AP-310)

Comprueban que la cifra que muestra el panel es la del backend, y la accesibilidad básica del marco. Están en `e2e/pruebas/`, con el identificador del caso en el título (DEC-035).

- **Sin backend:** `playwright.config.ts` levanta `ng serve` en el puerto 4310 con `e2e/proxy.e2e.json`, que no lleva a ningún servidor. Cada prueba responde la API desde el navegador con los datos sintéticos de `e2e/datos/` (`e2e/soporte/api-sintetica.ts`). Una llamada sin respuesta preparada recibe un 404 y queda anotada. Así **nunca toca una base con datos reales**, aunque haya un backend corriendo en el 8080.
- **Navegador:** el Chromium de Playwright (`npx playwright install chromium`) o uno del sistema con `PLAYWRIGHT_CHROMIUM=/ruta/al/chromium npm run e2e`.
- **Capturas de referencia** de cada pantalla, a 1440 y a 400 px: `CAPTURAS=/carpeta/fuera/del/repositorio npx playwright test capturas`. Sin `CAPTURAS`, esa prueba se omite.
- **No se ejecutan mientras corre otro `ng serve` del mismo directorio:** `npm ci` y la compilación comparten `node_modules` y `.angular/`.

### Probar el panel en local (AP-192)

1. **Base de datos:** levantarla con compose (arriba).
2. **Backend:** arrancar el `.jar` con `SPRING_PROFILES_ACTIVE=local` y sus variables. Escucha en `http://localhost:8080`.
3. **Panel:** en `angular-workspace/`, ejecutar `npx ng serve` y abrir `http://localhost:4200`. El proxy de `proxy.conf.json` lleva `/api` al backend, en el mismo origen. Los navegadores aceptan las cookies `Secure` en `localhost`.
4. **Entrar** con `analista@sintetico.invalid`. Para los demás roles, el perfil `local` crea también `contadora@`, `auditor@` y `admin@sintetico.invalid` (AP-233): la auditoría, por ejemplo, no la ve el analista.
5. **Recorrer las cinco pantallas,** con la entrega y el reporte del generador sintético:
   - acceso;
   - carga de la liquidación de Diners y del reporte del ERP;
   - cortes y corrida, con la ecuación;
   - errores por motivo;
   - archivo para el ERP.

El aviso fijo "Datos sintéticos y formatos provisionales" está en todas las pantallas (DEC-059 p. 4). Los tipos del contrato están transcritos a mano en `core/api/contrato.ts` hasta que se apruebe un generador de tipos.

Cuatro dependencias de la construcción (`esbuild`, `lmdb`, `@parcel/watcher`, `msgpackr-extract`) piden ejecutar scripts de instalación. No están aprobados y no hacen falta: la construcción y las pruebas pasan sin ellos.
