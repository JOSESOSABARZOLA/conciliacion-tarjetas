---
name: diseno-api
description: Propone un cambio del contrato OpenAPI de la conciliación de tarjetas (contrato primero) y, una vez aprobado, guía su implementación en el backend y en el panel. Úsala cuando una historia necesita una operación, un campo o un error que el contrato no tiene.
---

# Diseño de la API

1. **Comprueba** si el contrato (`contrato/openapi/conciliacion-api-v1.yaml`) ya tiene lo que la historia necesita.
2. **Si no lo tiene, propón el cambio** en el YAML siguiendo sus convenciones: rutas en español, plural y con guiones; acciones de negocio como `POST` a un verbo; campos en `camelCase` con sufijos `Id` y `At`; valores y códigos en mayúsculas con guion bajo; errores con el modelo aprobado y `X-Request-Id`.
3. **El cambio va solo**, en su propia solicitud de cambio, y lo aprueba el líder técnico antes de implementarse.
4. **Después**, el backend escribe sus DTO a mano y la prueba de contrato compara lo publicado por springdoc con el YAML; el panel regenera sus tipos.
5. Lo que el YAML marca como "estructura no definida" no se implementa hasta definirlo.
