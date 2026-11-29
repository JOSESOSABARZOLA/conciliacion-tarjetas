# Docker

Todavía vacía. Aquí irán:

| Archivo | Qué |
|---|---|
| `backend/Dockerfile` | Imagen `conciliacion-backend`: el ejecutable de `mvn verify` y los YAML de los packs |
| `panel/Dockerfile` | Imagen `conciliacion-panel`: la salida de `ng build` y su servidor web |
| `rpa/Dockerfile` | Imagen `conciliacion-rpa` (Hito 3) |
| `postgres/init/` | Roles y esquema de la base local |
| `compose.local.yaml` | PostgreSQL 18 y, con el perfil `app`, backend y panel |
| `compose.desarrollo.yaml` | El servidor de desarrollo temporal |

Escribir o cambiar Dockerfiles y compose compartidos requiere aprobación previa. Las reglas: las imágenes empaquetan lo ya construido y probado, las bases van fijadas por huella, nada de secretos, usuario sin privilegios y una red por zona de confianza.
