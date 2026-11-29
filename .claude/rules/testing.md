---
paths:
  - "**/src/test/**"
  - "angular-workspace/**/*.spec.ts"
  - "angular-workspace/e2e/**"
  - "config/banks/**/samples/**"
  - "config/banks/**/golden/**"
---

# Pruebas

- **TDD en los cálculos monetarios.** Cobertura de 90 % de instrucciones y de ramas en `calculation/`, `matching/` y `control/` del núcleo (DEC-033).
- El identificador del caso (`CP-nnn-mm-k`, `CP-CTnn-k`, `CP-RNFnnn-k`, `CP-SECnnn-k`, `CP-VFnn-k`, `GLD-<código>-nnn`, `BD-Tnn`) va en `@DisplayName` o en el título de Playwright (DEC-035).
- Clases de prueba `<Clase>Test`; etiquetas de JUnit `integracion`, `contrato`, `arquitectura`, `golden` y `rendimiento`. `mvn -B verify` ejecuta todo menos `rendimiento`.
- Las pruebas con base de datos, de la API, de contrato, de arquitectura, los golden files y el rendimiento viven en `conciliacion-api/src/test`, el único módulo con la aplicación y las migraciones.
- **Solo datos sintéticos**, o anonimizados con aprobación. Lo probado solo con sintéticos queda `pendiente-validar-con-real`. Ningún archivo real.
- **Golden files:** byte a byte; una diferencia de un centavo o de un registro rompe la construcción; **regenerar una salida esperada necesita aprobación**.
- Archivos maliciosos de prueba: los genera la propia prueba; no se versionan.
