---
name: base-datos
description: Escribe o revisa una migración de Flyway, una consulta o la persistencia de la conciliación de tarjetas, comprobando antes la aprobación, el impacto, la compatibilidad y la reversa. Úsala para cualquier cambio de base de datos.
---

# Base de datos

1. **Comprueba la aprobación** del líder técnico para crear o cambiar migraciones. Sin ella, detente y propón.
2. **Impacto y compatibilidad:** qué tablas, datos y consultas afecta; si rompe algo existente.
3. **Escribe** `V<NNN>__<descripcion>.sql` (o `R__<contenido>.sql` para datos repetibles), con los nombres del modelo aprobado, en el esquema `conciliacion`, y los permisos uno a uno.
4. **Reversa escrita** en el propio archivo; una migración aplicada nunca se edita.
5. **Pruebas** con PostgreSQL 18 real (Testcontainers), con su identificador `BD-Tnn` si es del modelo.
6. **Nada destructivo** se ejecuta: se prepara para el líder técnico, con respaldo previo.
