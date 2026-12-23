# Variables de entorno

Se mantiene en el mismo cambio que [`.env.example`](../../.env.example). Ninguna credencial real aparece en el repositorio.

| Variable | ¿Secreto? | Obligatoria al arrancar | Para qué |
|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | No | **Sí**: exactamente uno de `local`, `staging` o `prod` (P-01) | Perfil de Spring |
| `LOCAL_POSTGRES_PUERTO` | No | No: solo el compose local | Puerto local de PostgreSQL (solo en `127.0.0.1`) |
| `LOCAL_POSTGRES_SUPERUSUARIO_CLAVE` | Desechable, solo local | No: solo el compose local | Contraseña del superusuario del contenedor local |
| `SPRING_DATASOURCE_URL` | No | **Sí** (CP-SEC072-3) | Dirección de la base de datos |
| `SPRING_DATASOURCE_USERNAME` | No | **Sí**: sin ella no hay conexión y la aplicación se detiene (sin prueba propia) | Rol de la aplicación (`conciliacion_app`) |
| `SPRING_DATASOURCE_PASSWORD` | Sí | **Sí**, igual que la anterior | Su contraseña |
| `SPRING_FLYWAY_USER` | No | **Sí**: sin ella Flyway usaría el rol de la aplicación, que no puede crear objetos, y la aplicación se detiene (sin prueba propia) | Rol dueño del esquema (`conciliacion_owner`), solo para las migraciones |
| `SPRING_FLYWAY_PASSWORD` | Sí | **Sí**, igual que la anterior | Su contraseña |
| `CONCILIACION_ALMACEN_RUTA` | No | **Sí** (SEC-072) | Ruta del almacén de archivos (DEC-023) |
| `CONCILIACION_PACKS_RUTA` | No | **Sí** (CP-SEC072-4) | Carpeta `config/` con los esquemas, el pack común y los de los liquidadores (AP-186) |
| `CONCILIACION_PACKS_COMMIT` | No | **Sí** (CP-SEC072-5) | Commit de Git del que viene esa carpeta; se sella en cada pack desplegado. En local: `git rev-parse HEAD` |
| `CONCILIACION_ENTRADA_TAMANO` | No | **Sí** (CP-SEC072-6) | Tamaño máximo de un archivo de entrada, en bytes (DEC-014). Provisional: 20 MiB hasta medir los reales (AP-188; TSK-020) |
| `CONCILIACION_ENTRADA_FILAS` | No | **Sí** (CP-SEC072-6) | Filas máximas de una hoja de Excel, cabecera incluida (DEC-014; SEC-052). Provisional: 65.536, el máximo de un `.xls` (AP-188) |
| `CONCILIACION_ENTRADA_ZIP_MIEMBROS` | No | **Sí** (CP-SEC072-6) | Archivos que puede traer un ZIP, sin contar las copias en texto (`.txt`), que se descartan (AP-390). Provisional: 16 |
| `CONCILIACION_ENTRADA_ZIP_DESCOMPRIMIDO` | No | **Sí** (CP-SEC072-6) | Suma máxima de lo descomprimido de un ZIP, en bytes, sin contar las copias en texto (AP-390). Provisional: 64 MiB |
| `CONCILIACION_ENTRADA_ZIP_RELACION` | No | **Sí** (CP-SEC072-6) | Relación máxima entre lo descomprimido y el ZIP, contra las bombas de descompresión; aquí sí cuentan las copias en texto (AP-390). Provisional: 100 |
| `CONCILIACION_CORRIDA_BLOQUE` | No | **Sí** (CP-SEC072-9) | Vales que se escriben en cada transacción de un paso de la corrida (TRX-04). Provisional: 1.000 hasta medirlo con 72.000 líneas (AP-191; BDT-19; TSK-020) |
| `CONCILIACION_CORRIDA_SIMULTANEAS` | No | No: 7 | Corridas que corren a la vez; las demás esperan su turno en orden de llegada, ya en ejecución (OPT-14; AP-358; documento 20 de rendimiento, D1). Cada corrida carga su corte en memoria: subirla pide más heap. Si la aplicación se reinicia, las que esperaban pasan a fallidas y se lanzan otra vez |
| `CONCILIACION_BASE_ESPERA_MAXIMA` | No | No: 300 | Segundos que la aplicación espera una respuesta de la base antes de dar la consulta por fallida (HV-08; AP-343). Así una corrida no se queda en ejecución bloqueando su corte si la base deja de responder. `0` espera sin límite. Tiene que pasar con margen la consulta más larga de una corrida. No se aplica a Flyway |
| `CONCILIACION_RECEPCION_CARPETA` | No | No: vacía, no hay recepción automática | Carpeta local que hace de SFTP (DEC-059), con una subcarpeta por banco. Tiene que existir al arrancar (CP-SEC072-8) |
| `CONCILIACION_RECEPCION_INTERVALO` | No | **Sí si hay carpeta** (CP-SEC072-7) | Cada cuánto se revisa la carpeta, en formato ISO-8601 (`PT1M`), desde que termina la revisión anterior |
| `CONCILIACION_PANEL_RUTA` | No | No: vacía, la aplicación no sirve el panel | Carpeta con el panel compilado (`index.html`), que la aplicación sirve en el mismo puerto (DEC-075). La imagen la fija en `/app/panel`; en el perfil `local` se deja vacía y el panel corre con `ng serve`. Si se da y no contiene `index.html`, la aplicación no arranca |
| `CONCILIACION_ACCESO_CLAVE_LONGITUD` | No | **Sí** en `staging` y `prod`; no se usa en `local` | Longitud mínima de una contraseña nueva de las cuentas propias, 8 o más (DEC-075; Q-82) |
| `CONCILIACION_ACCESO_INTENTOS` | No | **Sí** en `staging` y `prod` | Intentos fallidos seguidos que bloquean una cuenta (DEC-075; Q-82) |
| `CONCILIACION_ACCESO_BLOQUEO_MINUTOS` | No | **Sí** en `staging` y `prod` | Minutos que dura el bloqueo; 15 en preproducción (AP-516). El administrador lo levanta antes con una contraseña temporal |
| `CONCILIACION_ADMIN_INICIAL_EMAIL`, `_NOMBRE` | No | No: las tres o ninguna | El primer administrador, que se crea al arrancar si no hay ningún administrador activo (DEC-075 §2.2) |
| `CONCILIACION_ADMIN_INICIAL_CLAVE` | **Sí** | No: con las dos anteriores | Su contraseña temporal: cumple la política y debe cambiarse en el primer ingreso. Se retira después |
| `CONCILIACION_ADMIN_RECUPERACION_EMAIL`, `_HASTA` | No | No: las tres o ninguna | Recuperación de un administrador que ya existe, cuando nadie puede darle una contraseña temporal desde el panel (AP-518). `_HASTA`: fecha y hora con zona, como mucho 24 horas después del arranque; la solicitud se aplica una sola vez. Una vencida o ya aplicada solo avisa; una incorrecta impide el arranque |
| `CONCILIACION_ADMIN_RECUPERACION_CLAVE` | **Sí** | No: con las dos anteriores | La contraseña temporal de la recuperación: cumple la política y debe cambiarse al entrar. Se retira después |

### Solo en el compose de preproducción

`docker/compose.preproduccion.yaml` (DEC-075) lee además estas variables de su `.env`; la aplicación no las ve. Guía: [`../operacion/instalacion-preproduccion.md`](../operacion/instalacion-preproduccion.md).

| Variable | ¿Secreto? | Obligatoria | Para qué |
|---|---|---|---|
| `CONCILIACION_IMAGEN_ETIQUETA` | No | **Sí** | Etiqueta de la imagen cargada con `docker load` (`sha-<12 caracteres del commit>`) |
| `POSTGRES_SUPERUSUARIO_CLAVE` | Sí | Solo con `--profile base-local` | Contraseña del superusuario del PostgreSQL del compose |
| `CONCILIACION_PUBLICAR_EN` | No | No: `127.0.0.1` | Interfaz por la que llega el proxy de VERIS |
| `CONCILIACION_PUERTO` | No | No: `8080` | Puerto publicado en esa interfaz |
| `CONCILIACION_MEMORIA` | No | No: `4g` | Límite de memoria del contenedor; el heap es el 75 % |
| `CONCILIACION_RECEPCION_ORIGEN` | No | No: el volumen `conciliacion-recepcion` | Carpeta del servidor (o volumen) que se monta en `/datos/recepcion` para la recepción automática |

Las del SFTP real, los portales, el ERP y la identidad se añaden con las tareas que las usan.

## Cómo se valida

- **El perfil** lo comprueba `api/configuracion/ValidadorDePerfil` antes de crear nada. Si no hay perfil, hay otro o hay varios, la aplicación se detiene con un mensaje que nombra `SPRING_PROFILES_ACTIVE`. Las pruebas no usan perfil (P-04).
- **Las propiedades propias** son `record` con `@ConfigurationProperties` y `@Validated`, en `batch/configuracion/` o en `api/configuracion/`, según quién las use. Si falta una obligatoria, Spring se detiene con "APPLICATION FAILED TO START", y dice la propiedad, el valor y el motivo.

## Cómo se añade un grupo de propiedades

1. Un `record` con el prefijo `conciliacion.<grupo>` y sus restricciones (`@NotBlank`, `@NotNull`, `@Positive`…), con un mensaje que nombre la variable.
2. **Ningún valor inventado.** Lo que depende de VERIS o de una medición no lleva valor por omisión en `staging` ni en `prod`, así que la aplicación no arranca sin él.
3. En el mismo cambio, la variable va en `.env.example`, en esta tabla y en el perfil que la use.
4. Una prueba de arranque que demuestre que sin ella la aplicación no arranca (`CP-SEC072-k`).

Las propiedades propias van bajo `conciliacion.`. Si una variable de entorno las sobrescribe, sus segmentos son de una sola palabra, porque Spring Boot quita los guiones al pasar de propiedad a variable.
