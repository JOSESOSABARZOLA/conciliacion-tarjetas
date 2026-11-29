---
paths:
  - "contrato/**"
  - "conciliacion-api/src/main/java/**/web/**"
  - "angular-workspace/projects/panel/src/app/core/api/**"
---

# API

- **Contrato primero:** `contrato/openapi/conciliacion-api-v1.yaml` es la referencia (DEC-029, DEC-050). Un cambio de la API empieza por una solicitud de cambio que **solo** modifica ese YAML, la aprueba el líder técnico y después se implementa.
- El backend escribe sus DTO a mano; la construcción compara lo publicado por springdoc-openapi con el YAML.
- Rutas en español, en plural y con guiones; acciones de negocio como `POST` a un verbo en infinitivo; base `/api/v1`.
- Campos en `camelCase`; referencias con sufijo `Id`; fechas y horas con sufijo `At`; valores de lista y códigos de error en `MAYUSCULAS_CON_GUION_BAJO`.
- Errores con el modelo aprobado (RFC 9457) y la cabecera `X-Request-Id` en toda respuesta.
- Lo que el YAML marca como "estructura no definida" no se implementa hasta definirlo.
