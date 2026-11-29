# Variables de entorno

Se mantiene en el mismo cambio que [`.env.example`](../../.env.example). Ninguna credencial real aparece en el repositorio.

| Variable | ¿Secreto? | Para qué |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | No | Perfil: `local`, `staging` o `prod` |
| `LOCAL_POSTGRES_PUERTO` | No | Puerto local de PostgreSQL (solo en `127.0.0.1`) |
| `LOCAL_POSTGRES_SUPERUSUARIO_CLAVE` | Desechable, solo local | Contraseña del superusuario del contenedor local |
| `SPRING_DATASOURCE_URL` | No | Dirección de la base de datos |
| `SPRING_DATASOURCE_USERNAME` | No | Rol de la aplicación (`conciliacion_app`) |
| `SPRING_DATASOURCE_PASSWORD` | Sí | Su contraseña |
| `SPRING_FLYWAY_USER` | No | Rol dueño del esquema (`conciliacion_owner`), solo para las migraciones |
| `SPRING_FLYWAY_PASSWORD` | Sí | Su contraseña |
| `CONCILIACION_ALMACEN_RUTA` | No | Ruta del almacén de archivos |

Las del SFTP, los portales, el ERP y la identidad se añaden con las tareas que las usan. Las propiedades propias van bajo `conciliacion.` y, si una variable las sobrescribe, con segmentos de una sola palabra, porque Spring Boot quita los guiones al pasar de propiedad a variable.
