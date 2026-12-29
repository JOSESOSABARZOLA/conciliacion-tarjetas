# Instalación en preproducción de VERIS

Cómo instalar la conciliación de tarjetas en un servidor de preproducción de VERIS: una imagen Docker con el backend y el panel, un compose y un archivo `.env` con la configuración y los secretos de VERIS (DEC-075). La instalación la hace TI de VERIS o el líder técnico; el equipo entrega los archivos y esta guía, y no instala ni publica nada.

> **Cuentas provisionales.** En esta versión cada persona entra con su correo y una contraseña propia del sistema (DEC-075, DEC-076). Se reemplazarán por la identidad de VERIS cuando TI la defina (Q-21).
>
> **Datos.** Mientras no se decida el tratamiento de los datos personales de los insumos (Q-58), preproducción trabaja con datos sintéticos o anonimizados.

## 1. Qué se entrega

El equipo construye la imagen con `scripts/empaquetado/construir-imagen.sh`, que prueba y compila antes de empaquetar. Deja en `dist/imagen/`:

| Archivo | Qué |
|---|---|
| `conciliacion-backend_<etiqueta>.tar.gz` | La imagen `conciliacion-backend:<etiqueta>`, con el backend, el panel y los packs de los liquidadores. La etiqueta es `sha-` más el commit |
| `conciliacion-backend_<etiqueta>.tar.gz.sha256` | Su suma SHA-256, para comprobar que el archivo llegó entero |
| `compose.preproduccion.yaml` | Los servicios: `backend` y, opcional, `postgres` |
| `postgres/init/crear-roles-y-esquema.sh` | Roles y esquema de la base, solo si PostgreSQL va en el mismo compose |

Además se usa como plantilla el `.env.example` de la raíz del repositorio. El significado de cada variable está en [../configuracion/variables.md](../configuracion/variables.md).

La imagen no contiene secretos ni datos: la configuración y las contraseñas llegan por el `.env` al arrancar. Sin las obligatorias, la aplicación no arranca.

## 2. Requisitos del servidor

| Qué | Requisito | Nota |
|---|---|---|
| Docker Engine | Con el plugin `docker compose` 2.20 o superior | El compose usa dependencias opcionales entre servicios |
| Memoria | 4 GiB para el backend (`CONCILIACION_MEMORIA`) más la de PostgreSQL si va en el mismo servidor | El 75 % del límite del contenedor es para el heap |
| Disco | Unos 600 MB para la imagen, más el almacén de archivos y, si va aquí, la base | El crecimiento depende del volumen y de la retención (punto 36 de la solicitud a VERIS) |
| Red | El proxy o balanceador de VERIS debe llegar al puerto publicado | PostgreSQL nunca se publica |
| Internet | No hace falta para el backend | Para `--profile base-local`, el servidor descarga `postgres:18.7` por su huella. Si no tiene salida, el equipo entrega también esa imagen como archivo |
| Sistema operativo | POR_CONFIRMAR | Puntos 33 a 37 de la solicitud a VERIS |

## 3. La base de datos

PostgreSQL 18 (DEC-005). Hay dos opciones; VERIS elige una.

### 3.1 PostgreSQL de VERIS

Quien administra la base crea, una sola vez, la base `conciliacion`, tres roles y el esquema. Es lo mismo que hace `crear-roles-y-esquema.sh`:

```sql
CREATE ROLE conciliacion_owner LOGIN PASSWORD '<clave del dueño>';
CREATE ROLE conciliacion_app LOGIN PASSWORD '<clave de la aplicación>';
CREATE ROLE conciliacion_lectura LOGIN;    -- sin clave: recibe los permisos de lectura, pero no puede entrar
CREATE DATABASE conciliacion;
-- conectado a la base conciliacion:
REVOKE ALL ON DATABASE conciliacion FROM PUBLIC;
GRANT CONNECT, TEMPORARY ON DATABASE conciliacion TO conciliacion_owner, conciliacion_app, conciliacion_lectura;
CREATE SCHEMA IF NOT EXISTS conciliacion AUTHORIZATION conciliacion_owner;
```

- Las tablas las crea la aplicación al arrancar, con el rol dueño (Flyway). No se crean a mano.
- La aplicación trabaja con `conciliacion_app`. El rol de lectura no ve las huellas de las contraseñas (V012).
- No hacen falta extensiones.
- La cuenta de Banco Pichincha, donde acredita Diners, la registra la aplicación al arrancar con el nombre «Pichincha – cuenta principal». Es una etiqueta: no hace falta el número real (AP-540).
- El contenedor del backend debe poder llegar al servidor de base de datos.

En el `.env`: `SPRING_DATASOURCE_URL=jdbc:postgresql://<servidor>:<puerto>/conciliacion`, más los usuarios y las claves de los dos roles (§5).

### 3.2 PostgreSQL en el mismo compose

Con `--profile base-local`, el compose levanta también `postgres:18.7`, sin puertos publicados, en una red interna que solo comparte con el backend. Al crear el volumen vacío, `postgres/init/crear-roles-y-esquema.sh` crea los roles y el esquema con las claves del `.env`.

- En el `.env`: `SPRING_DATASOURCE_URL=jdbc:postgresql://postgres:5432/conciliacion` y `POSTGRES_SUPERUSUARIO_CLAVE`.
- Los respaldos son responsabilidad de quien opera el servidor (§8.3).
- La carpeta `postgres/` debe quedar junto al compose.

## 4. HTTPS

**HTTPS es obligatorio.** La cookie de sesión es `Secure`: por HTTP el navegador no la envía, y el acceso falla aunque la contraseña sea correcta.

### 4.1 Opción principal: el proxy de VERIS (DEC-075, punto 8)

El proxy o balanceador de VERIS pone el certificado y reenvía a la aplicación por la red interna:

- **Destino:** `http://<servidor>:<CONCILIACION_PUERTO>`. El compose publica el puerto solo en `CONCILIACION_PUBLICAR_EN`; por omisión, `127.0.0.1`, que sirve si el proxy corre en el mismo servidor. Si corre en otro, se pone la dirección de la interfaz por la que llega.
- **Cabeceras:** `X-Forwarded-Proto: https`, `X-Forwarded-For` y `Host` (o `X-Forwarded-Host`). La aplicación las usa para saber que la petición llegó por HTTPS.
- **Tamaño de las peticiones:** al menos `CONCILIACION_ENTRADA_TAMANO` (20 MiB con el valor provisional). Muchos proxies traen 1 MiB por omisión y las cargas fallarían con un 413.
- **Tiempo de espera de lectura:** al menos el de `CONCILIACION_BASE_ESPERA_MAXIMA` (300 s), para que una carga grande o una descarga no se corten.
- **Cookies y cabeceras:** el proxy no debe quitar `SESION`, `XSRF-TOKEN` ni la cabecera `X-XSRF-TOKEN`.
- Una sola ruta: el panel y la API van por el mismo nombre y el mismo puerto (`/` y `/api/v1`).

### 4.2 Alternativa: HTTPS en la propia aplicación

Spring Boot puede servir HTTPS con el certificado de VERIS en un almacén PKCS12 montado de solo lectura. Necesita un archivo compose adicional y variables `SERVER_SSL_*`, que el equipo prepara si VERIS elige esta opción.

## 5. El archivo `.env`

Se crea junto al compose a partir de `.env.example`, con los valores de VERIS, y se protege: `chmod 600 .env`. **Nunca va a Git ni se envía por correo o chat.**

| Variable | Valor en preproducción |
|---|---|
| `CONCILIACION_IMAGEN_ETIQUETA` | La etiqueta de la imagen entregada (`sha-…`) |
| `SPRING_PROFILES_ACTIVE` | `staging` |
| `SPRING_DATASOURCE_URL`, `_USERNAME`, `_PASSWORD` | La base y el rol `conciliacion_app` (§3) |
| `SPRING_FLYWAY_USER`, `_PASSWORD` | El rol `conciliacion_owner` |
| `POSTGRES_SUPERUSUARIO_CLAVE` | Solo con `--profile base-local` |
| `CONCILIACION_ENTRADA_*`, `CONCILIACION_CORRIDA_BLOQUE` | Los de `.env.example` (provisionales hasta medir los archivos reales) |
| `CONCILIACION_PUERTO`, `CONCILIACION_PUBLICAR_EN` | Puerto e interfaz por los que llega el proxy (por omisión 8080 y 127.0.0.1) |
| `CONCILIACION_MEMORIA` | Límite de memoria del backend (por omisión `4g`) |
| `CONCILIACION_RECEPCION_CARPETA`, `_ORIGEN`, `_INTERVALO` | Vacías: sin recepción automática. Para activarla, `CONCILIACION_RECEPCION_CARPETA=/datos/recepcion` y `CONCILIACION_RECEPCION_ORIGEN` con la carpeta del servidor que recibe los archivos (DEC-059) |
| `CONCILIACION_ACCESO_CLAVE_LONGITUD` | La longitud mínima de la contraseña que fije TI de VERIS (Q-82); la aplicación no acepta menos de 8 |
| `CONCILIACION_ACCESO_INTENTOS` | Intentos fallidos seguidos antes del bloqueo (Q-82) |
| `CONCILIACION_ACCESO_BLOQUEO_MINUTOS` | `15` (AP-516) |
| `CONCILIACION_ADMIN_INICIAL_EMAIL`, `_NOMBRE`, `_CLAVE` | El primer administrador (§6.2). Se retiran después de su primer ingreso |

Mientras TI no responda Q-82, el líder técnico fija la longitud y los intentos de preproducción. No tienen valor por omisión a propósito.

## 6. Instalación

En el servidor, en una carpeta propia (por ejemplo `/opt/conciliacion`), con los archivos de §1 y el `.env`.

### 6.1 Cargar y arrancar

```bash
sha256sum -c conciliacion-backend_<etiqueta>.tar.gz.sha256      # debe decir OK
docker load -i conciliacion-backend_<etiqueta>.tar.gz
chmod 600 .env
docker compose -f compose.preproduccion.yaml --env-file .env config -q    # sin salida: el .env está completo
docker compose -f compose.preproduccion.yaml --env-file .env up -d --wait
```

Con PostgreSQL en el mismo compose, se añade `--profile base-local` a los dos últimos comandos.

`config -q` dice qué variable falta (`falta … en .env`). `--wait` espera a que el backend esté sano; el primer arranque aplica las migraciones y puede tardar uno o dos minutos.

### 6.2 Primer administrador

1. En el registro (`docker compose -f compose.preproduccion.yaml logs backend`) aparece `Primer administrador creado (usuario N): debe cambiar su contraseña al entrar`. El registro nunca muestra el correo ni la contraseña.
2. El administrador abre la dirección HTTPS del proxy, entra con el correo y la contraseña de `CONCILIACION_ADMIN_INICIAL_*` y la cambia: hasta hacerlo, el panel no le deja hacer nada más.
3. Se borran del `.env` las tres variables `CONCILIACION_ADMIN_INICIAL_*` y se recrea el contenedor con el mismo `up -d --wait`. Si se quedan, no se usan (ya hay un administrador activo), pero la contraseña inicial seguiría en el servidor.

Si las tres variables faltan y no hay ningún administrador activo, la aplicación arranca y lo avisa en el registro: nadie podría dar de alta usuarios. Si están incompletas, el correo no es válido o la contraseña no cumple la política, la aplicación no arranca y el registro dice por qué.

### 6.3 Usuarios

El administrador da de alta a cada persona en **Configuración → Usuarios**, con su rol y una contraseña temporal. La contraseña temporal se entrega por un canal interno de VERIS; la persona la cambia en su primer ingreso.

- Roles: Analista, Contadora, Auditor y Administrador (segregación de funciones, DEC-022).
- Los usuarios no se borran: se desactivan. Firman corridas, cruces y la auditoría.
- **Se recomiendan dos administradores activos.** Un administrador no puede desactivarse ni quitarse su propio rol. Si el único olvida su contraseña, TI lo recupera con §8.5.

## 7. Comprobación después de instalar

| Comprobación | Resultado esperado |
|---|---|
| `docker compose … ps` | `backend` (y `postgres`, si va) en estado `healthy` |
| Registro del backend | `Successfully applied … migrations`, sin errores |
| `https://<dirección>/` | La pantalla de acceso, con campo de contraseña |
| Entrar con un correo y una contraseña equivocada | «El correo o la contraseña no son correctos» |
| Entrar bien | El resumen del panel; la sesión sigue al navegar (si se pierde, revisar §4) |
| Cargar un archivo de prueba | Se valida; si el proxy responde 413, revisar el tamaño de las peticiones (§4.1) |
| **Configuración → Usuarios** | Solo visible para el administrador |

## 8. Operación

### 8.1 Parar, arrancar y ver el registro

```bash
docker compose -f compose.preproduccion.yaml --env-file .env stop
docker compose -f compose.preproduccion.yaml --env-file .env up -d --wait
docker compose -f compose.preproduccion.yaml logs --since 1h backend
```

Los contenedores se reinician solos tras un reinicio del servidor (`restart: unless-stopped`). Parar con `down` no borra los volúmenes; **`down -v` sí, y con ellos los datos**.

### 8.2 Actualizar a una versión nueva

1. Respaldar la base y el almacén (§8.3): las migraciones no tienen vuelta atrás automática.
2. `sha256sum -c` y `docker load -i` del archivo nuevo.
3. Cambiar `CONCILIACION_IMAGEN_ETIQUETA` en el `.env`, y las variables nuevas que indique la versión.
4. `docker compose … up -d --wait`. La aplicación aplica las migraciones nuevas al arrancar.
5. Volver a la versión anterior es restaurar el respaldo y poner la etiqueta anterior.

### 8.3 Respaldos

- **Base de datos.** Con PostgreSQL de VERIS, su procedimiento habitual. Con `base-local`, por ejemplo: `docker compose … exec -T postgres pg_dump -U postgres -Fc conciliacion > conciliacion-$(date +%F).dump`, guardado fuera del servidor.
- **Almacén de archivos.** El volumen `conciliacion-almacen` guarda los archivos cargados; se respalda junto con la base, que los referencia.
- La periodicidad y la retención las fija VERIS (punto 36 de la solicitud).

### 8.4 Cuentas bloqueadas y contraseñas olvidadas

- Tras `CONCILIACION_ACCESO_INTENTOS` fallos seguidos, la cuenta se bloquea 15 minutos, aunque después se escriba la contraseña correcta. Pasado ese tiempo, vuelve a entrar.
- Para desbloquearla antes, o si la persona olvidó su contraseña, el administrador le da una contraseña temporal en **Configuración → Usuarios**.
- Todo queda en la auditoría: altas, cambios, contraseñas restablecidas o cambiadas y bloqueos, sin las contraseñas.
- Si quien no puede entrar es el **único administrador**, nadie puede darle una temporal desde el panel: TI lo recupera con §8.5.

### 8.5 Recuperar a un administrador (AP-518)

Solo cuando ningún otro administrador puede darle una contraseña temporal desde el panel. La pide quien autorice VERIS y la hace TI, que tiene acceso al servidor.

1. En el `.env`, las tres juntas:
   - `CONCILIACION_ADMIN_RECUPERACION_EMAIL`: el correo del administrador, que ya existe;
   - `CONCILIACION_ADMIN_RECUPERACION_CLAVE`: una contraseña temporal que cumpla la política;
   - `CONCILIACION_ADMIN_RECUPERACION_HASTA`: hasta cuándo vale la solicitud, con su zona, por ejemplo `2026-12-23T18:00-05:00`. Como mucho, 24 horas después del arranque.
2. Recrear el contenedor: `docker compose -f compose.preproduccion.yaml --env-file .env up -d --wait`. El servicio se interrumpe mientras arranca.
3. En el registro aparece `Administrador recuperado (usuario N): debe cambiar su contraseña al entrar`. Sus intentos vuelven a cero, se quita el bloqueo y, si estaba inactivo, se reactiva. La auditoría lo registra como `ADMINISTRADOR_RECUPERADO`, firmado por el SISTEMA, sin la contraseña.
4. El administrador entra con la contraseña temporal y la cambia.
5. TI borra las tres variables del `.env` y vuelve a recrear el contenedor cuando convenga.

La solicitud es de **un solo uso**: un reinicio con las mismas variables no vuelve a cambiar la contraseña, y pasado `HASTA` ya no hace nada. En los dos casos el registro avisa de que hay que retirarlas. Si faltan variables, `HASTA` no es válido o pasa de 24 horas, la contraseña no cumple la política o el correo no es de un administrador, la aplicación no arranca y el registro dice por qué; se corrige o se retiran las variables.

## 9. Problemas frecuentes

| Síntoma | Causa probable | Qué hacer |
|---|---|---|
| `config -q` dice `falta … en .env` | Variable obligatoria vacía | Completarla (§5) |
| El backend no arranca y el registro dice `Binding to target … failed` | Un valor no válido (por ejemplo, longitud menor que 8) | Corregir el valor que nombra el mensaje |
| El backend no arranca por `CONCILIACION_ADMIN_INICIAL_*` | Las tres variables no van juntas, o la contraseña no cumple la política | Completarlas o retirarlas todas |
| Se entra pero la sesión se pierde enseguida | Acceso por HTTP, o el proxy no envía `X-Forwarded-Proto` | Entrar por HTTPS (§4) |
| `403` «token antifalsificación» | El proxy quita cookies o cabeceras | Revisar §4.1 |
| `413` al cargar un archivo | Límite de tamaño del proxy | Subirlo a `CONCILIACION_ENTRADA_TAMANO` |
| Backend `unhealthy` | No llega a la base o le falta memoria | Ver el registro; revisar `SPRING_DATASOURCE_URL` y `CONCILIACION_MEMORIA` |
| El único administrador no puede entrar | Contraseña olvidada o cuenta inactiva | Recuperarlo (§8.5). Se evita con dos administradores (§6.3) |
| El backend no arranca por `CONCILIACION_ADMIN_RECUPERACION_*` | Solicitud incompleta, `HASTA` no válido o a más de 24 horas, contraseña que no cumple la política o correo que no es de un administrador | Corregirla o retirar las tres variables (§8.5) |

## 10. Lo que TI de VERIS debe confirmar o aportar

Antes de instalar:

| # | Qué | Para qué | Referencia |
|---|---|---|---|
| 1 | Servidor: sistema operativo, CPU, memoria, disco y versión de Docker y de compose | §2 | Punto 33 |
| 2 | Base de datos: PostgreSQL de VERIS (versión 18, servidor, quién crea los roles) o en el mismo compose | §3 | Punto 33 |
| 3 | HTTPS: nombre del servicio, certificado, quién configura el proxy y sus límites de tamaño y tiempo | §4 | DEC-075 punto 8 |
| 4 | Red: interfaz y puerto por los que llega el proxy; reglas del cortafuegos | §4.1, §5 | Punto 33 |
| 5 | Política de contraseñas: longitud mínima e intentos antes del bloqueo; duración de la sesión (hoy, 30 minutos de inactividad) | §5 | Q-82 |
| 6 | Quién será el primer administrador (por su rol), el canal interno para entregar contraseñas temporales y quién autoriza una recuperación | §6.2, §6.3, §8.5 | DEC-075 punto 2; AP-518 |
| 7 | Respaldos: quién, cada cuánto y con qué retención | §8.3 | Punto 36 |
| 8 | Si preproducción recibirá archivos reales y con qué tratamiento de los datos personales | Nota inicial | Q-58, punto 38 |
| 9 | Si se activa la recepción automática por carpeta y qué carpeta del servidor la alimenta | §5 | DEC-059, punto 34 |
| 10 | Dónde se guardan los secretos del `.env` y quién los custodia | §5 | Punto 35 |
| 11 | A quién deben llegar las alertas | — | Punto 37 |
| 12 | La identidad definitiva que reemplazará a las cuentas provisionales | Nota inicial | Q-21 |
