---
name: revision-codigo
description: Pre-revisa un cambio o una solicitud de cambio de la conciliación de tarjetas con la lista de comprobación, las reglas de arquitectura, la revisión monetaria y la de seguridad, e informa hallazgos por gravedad. Úsala antes de pedir la revisión humana.
---

# Revisión de código

1. **Lista de comprobación** de `docs/desarrollo/plantilla-pr.md`.
2. **Arquitectura:** R-01 a R-10; dependencias entre módulos; nada de bancos en el núcleo; transacciones en los servicios.
3. **Revisión monetaria:** `BigDecimal` con escala 2 y `RoundingMode` explícito; `new BigDecimal(String)`; `compareTo`; ecuación de control; sin `double` ni `float`; importes como texto en los DTO.
4. **Seguridad:** entrada validada; archivos no confiables; permisos en el servidor; sin secretos ni datos personales.
5. **Pruebas:** existen, cubren los criterios y llevan su identificador; golden files sin regenerar sin aprobación.
6. **Documentación** y `.env.example` al día.
7. **Aprobación necesaria:** si toca lo monetario, packs, golden files, migraciones, seguridad, contrato, Docker, integración continua o dependencias nuevas, la aprobación final es del líder técnico.

Informe: hallazgos como bloqueante, importante o menor, con ruta y línea. La pre-revisión no sustituye a la revisión humana.
