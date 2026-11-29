# Arquitectura

- **Una sola aplicación de backend en una sola instancia**; los procesos periódicos, con el programador de Spring; cada ejecución, un job de Spring Batch (DEC-004, DEC-024).
- **Capas:** `conciliacion-api` → `conciliacion-batch` → `conciliacion-core`, nunca al revés (DEC-030). Los controladores solo usan servicios de aplicación; las transacciones se abren en los servicios.
- **Núcleo:** Java puro, sin Spring, sin JPA ni JDBC y sin nombres de bancos; se comunica por sus siete puertos (DEC-008). Un cambio que toca el núcleo y nombra un banco se rechaza.
- **Bancos:** lo propio de cada uno va en su pack (`config/banks/<id>/`) o, si el lector declarativo no alcanza, en un plugin de `batch`. Nunca en el núcleo.
- **Datos:** Spring Data JPA en lo interactivo, con `version_fila`; Spring JDBC y los escritores de Spring Batch en lo masivo (DEC-031). El repositorio de una tabla solo lo usa el servicio de su componente dueño.
- **RPA:** en su propio contenedor, sin acceso a la base de datos.
- **Sin** microservicios, WebFlux, colas, Redis ni caché. Sin tecnologías fuera del stack aprobado.
- **Un cambio de arquitectura no se hace**: se propone al líder técnico.
