---
name: pruebas
description: Diseña y escribe las pruebas de la conciliación de tarjetas con su identificador de caso, su nivel, su ubicación y sus datos sintéticos, incluidos los golden files. Úsala al cubrir criterios de aceptación o al añadir pruebas a un cambio.
---

# Pruebas

## Elegir nivel y lugar

| Qué | Dónde |
|---|---|
| Unitarias del núcleo (TDD en lo monetario) | `conciliacion-core/src/test/java` |
| Unitarias de `batch` sin base de datos | `conciliacion-batch/src/test/java` |
| Integración con PostgreSQL, API, contrato, arquitectura, golden files, rendimiento | `conciliacion-api/src/test/java`, con su etiqueta de JUnit |
| Panel | `*.spec.ts` junto al archivo; punta a punta en `angular-workspace/e2e/pruebas/` |

## Escribir

- El identificador del caso en el nombre visible: `@DisplayName("CP-001-04-1 …")` o el título de Playwright.
- Una prueba por caso; el caso dice qué criterio de aceptación cubre.
- Datos **sintéticos** con los casos borde, marcados `pendiente-validar-con-real`; nunca reales.
- Archivos maliciosos (bomba de descompresión, nombres con rutas, entidades externas, tipo disfrazado): los genera la prueba.

## Golden files

`config/banks/<id>/golden/GLD-<código>-<nnn>/` con `entrada/` (anonimizada o sintética), `esperado/` (salida completa) y `LEEME.md`. Se comparan byte a byte. **Regenerar `esperado/` necesita aprobación.**

## Cobertura

90 % de instrucciones y de ramas en cálculo, cruce y ecuación de control del núcleo, medido con JaCoCo.
