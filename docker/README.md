# Docker

| Archivo | Qué | Estado |
|---|---|---|
| `compose.local.yaml` | PostgreSQL 18.7 para la máquina de cada desarrollador (proyecto `conciliacion`, volumen `conciliacion-pgdata`) | Hecho (TSK-039, solo la parte local; AP-184) |
| `postgres/init/crear-roles-y-esquema.sh` | Roles y esquema de la base local (DEC-013 §2.2); lo ejecuta PostgreSQL al crear el volumen | Hecho |
| `backend/Dockerfile` | Imagen `conciliacion-backend`: el ejecutable de `mvn verify`, el panel de `ng build` y los YAML de los packs, en un solo puerto (DEC-075) | Hecho (AP-514); se construye con `scripts/empaquetado/construir-imagen.sh` |
| `panel/Dockerfile` | ~~Imagen `conciliacion-panel`~~ | No se crea: el panel va dentro de `conciliacion-backend` (DEC-075) |
| `rpa/Dockerfile` | Imagen `conciliacion-rpa` (Hito 3) | Pendiente |
| `compose.desarrollo.yaml` | El servidor de desarrollo temporal (DEC-053) | Pendiente |
| `compose.preproduccion.yaml` | Preproducción de VERIS: `backend` y, con `--profile base-local`, `postgres` sin puertos publicados; volúmenes `conciliacion-almacen`, `conciliacion-recepcion` y `conciliacion-pgdata` (DEC-075) | Hecho (AP-514); guía en [../docs/operacion/instalacion-preproduccion.md](../docs/operacion/instalacion-preproduccion.md) |

El perfil `app` de `compose.local.yaml`, que levanta también el backend y el panel, llega con sus imágenes. Mientras tanto, la aplicación corre en la máquina con `java -jar` y se conecta a este PostgreSQL. Cómo se arranca: [../docs/desarrollo/puesta-en-marcha.md](../docs/desarrollo/puesta-en-marcha.md).

Escribir o cambiar Dockerfiles y compose compartidos requiere aprobación previa. Las reglas:

- Las imágenes empaquetan lo ya construido y probado.
- Las bases van fijadas por versión y huella.
- Nada de secretos.
- Usuario sin privilegios y contenedores en UTC.
- Una red por zona de confianza; PostgreSQL solo se publica en `127.0.0.1`.
