---
paths:
  - "conciliacion-api/src/main/resources/db/**"
  - "conciliacion-batch/src/main/java/**/persistencia/**"
---

# Base de datos

- **Nombres del modelo aprobado**, en `snake_case` y en español; no se renombran (DEC-011).
- Esquema `conciliacion`; roles `conciliacion_owner` (migraciones), `conciliacion_app` (aplicación, sin borrado en las tablas de negocio) y `conciliacion_lectura` (DEC-013). Permisos dados uno a uno en una migración.
- Migraciones Flyway en SQL plano: `V<NNN>__<descripcion>.sql` y repetibles `R__<contenido>.sql`.
- **Crear o cambiar una migración necesita aprobación previa.** Antes: impacto, compatibilidad y estrategia de reversión escrita.
- **Una migración aplicada nunca se edita**: se corrige con otra.
- **Nada destructivo** (`DROP`, `TRUNCATE`, borrado masivo, quitar columnas, `clean`, `repair`) lo ejecuta Claude Code: lo prepara para el líder técnico.
- `ddl-auto=validate` como máximo fuera de local. Estado de cuenta inmutable; auditoría de solo inserción; sin `DELETE` en tablas particionadas.
- Pruebas con PostgreSQL 18 real mediante Testcontainers.
