# Contrato de la API del panel

`openapi/conciliacion-api-v1.yaml` es **la referencia del contrato** de la API entre el panel y el backend (OpenAPI 3.1, versión `0.3.0-borrador`).

Se copió en el primer commit del repositorio desde la documentación del proyecto, tras comprobar que su huella SHA-256 era la misma: `0644cf65b48e2001b59f7965d4f7b498430956ac87b9da669cafcd4db38471b4`.

## Cómo se cambia

1. **Primero el contrato.** Todo cambio de la API se propone en una solicitud de cambio que **solo** modifica este YAML.
2. **Lo aprueba el líder técnico** antes de implementarlo.
3. **Después se implementa**: el backend escribe a mano sus DTO y la integración continua compara lo que publica springdoc-openapi con este archivo; el panel genera sus tipos de él.

Las convenciones de rutas, nombres, errores y paginación están descritas en el propio YAML y en la documentación del proyecto.
