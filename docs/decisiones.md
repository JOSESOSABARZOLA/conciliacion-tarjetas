# Decisiones que gobiernan el código

Índice de las decisiones del proyecto (`DEC-nnn`) que fijan algo del código. El texto completo de cada una está en la documentación del proyecto; aquí solo se dice qué fija y dónde se nota.

| Decisión | Qué fija | Dónde |
|---|---|---|
| DEC-004 | Una sola aplicación de backend con los módulos `core`, `batch` y `api`; RPA en un contenedor aparte; panel estático | `conciliacion-api/` (la aplicación), `docker/` |
| DEC-005 | Versiones del stack: Java 21, Spring Boot 4.2.x, PostgreSQL 18, Angular 22, Node.js 24 LTS. Exactas y con su soporte: `docs/desarrollo/puesta-en-marcha.md` | `pom.xml` (y su Maven Enforcer), `angular-workspace/package.json` y `.npmrc`, `mise.toml` |
| DEC-008 | Núcleo sin Spring, sin JPA ni JDBC y sin nombres de bancos; siete puertos | `conciliacion-core/` |
| DEC-009, DEC-061 | Evaluador de expresiones propio del núcleo: la lista cerrada de funciones y la gramática ampliada con `and`, `or`, `not`, `in` y listas | `conciliacion-core/` (`expresiones/` y el puerto `puertos/EvaluadorExpresiones`); V10 en `pack/` |
| DEC-011, DEC-012, DEC-013, DEC-058 | Nombres de columnas, modelo de datos y sus ajustes antes de V001, esquema `conciliacion`, roles y migraciones (V005: el esquema de Spring Batch) | `conciliacion-api/src/main/resources/db/migration/`, `application.yml` (Flyway) |
| DEC-014 | Todo archivo de entrada es no confiable: tamaño máximo, ZIP acotado (archivos, descomprimido y relación de compresión; sin ZIP dentro, sin cifrado y, como mucho, con una carpeta en la raíz, que se quita del nombre: AP-254), tipo por el contenido y nombre que nunca es una ruta. Límites provisionales (AP-188) | `conciliacion-batch/aplicacion/ingesta/` (`IngestaService`, `ExpansionZip`); lectura del Excel con la normalización |
| DEC-015 a DEC-019 | Análisis de dependencias, de imágenes y de secretos, y sus herramientas | Integración continua |
| DEC-020 a DEC-022 | Autenticación, sesión en el servidor y segregación de funciones | `conciliacion-api/…/seguridad/` |
| DEC-023, DEC-024 | Almacén de archivos en un volumen, direccionado por huella (`aa/bb/<sha256>`) y de solo lectura; una sola instancia y procesos programados, cada ejecución un job de Spring Batch | Puerto `AlmacenArchivos` en `conciliacion-core/puertos/`; adaptador `conciliacion-batch/almacen/AlmacenArchivosVolumen`; job de recepción en `conciliacion-batch/jobs/` |
| DEC-025 | Bibliotecas aprobadas | `pom.xml` |
| DEC-026 a DEC-028 | Límites de tiempo, reintentos y correlación en los accesos externos | Adaptadores de `conciliacion-batch/` |
| DEC-029, DEC-050 | Contrato primero; la referencia está en `contrato/` | `contrato/`, DTO y tipos del panel |
| DEC-030, DEC-031 | Capas `api` → `batch` → `core`; JPA para lo interactivo y JDBC para lo masivo | Todos los módulos |
| DEC-032, DEC-033 | Cobertura con JaCoCo; 90 % de instrucciones y ramas en cálculo, cruce y ecuación de control | `conciliacion-core/` |
| DEC-034 a DEC-038 | Severidad de defectos, identificadores de casos de prueba, regresión de rendimiento, criterios de salida y evidencias | Pruebas |
| DEC-049 | Un solo repositorio, con áreas de backend y frontend | Este repositorio |
| DEC-051, DEC-052 | Integración continua con AWS CodeBuild y registro de imágenes en Amazon ECR | `buildspec.yml` (por crear), imágenes |
| DEC-054, DEC-055 | Configuración de Claude Code, permisos y hook de bloqueo | `CLAUDE.md`, `.claude/` |
| DEC-056 | Paquete raíz y grupo de Maven: `com.veris.conciliacion` | Todo el código Java |
| DEC-057 | Los pasos del job y los procesos programados no usan la persistencia: escriben a través del puerto de resultados y de los servicios dueños, con operaciones por lotes en la transacción del bloque; `persistencia/` en subpaquetes por componente | `conciliacion-batch/` (`corrida/`, con el job mínimo `normalizacion` de AP-189; `jobs/`, `aplicacion/`, `persistencia/`); regla R-06 |
| DEC-059 | Motor para las pruebas funcionales del 04-dic-2026: Diners de punta a punta, simuladores detrás de los puertos, solo datos sintéticos, lo no confirmado marcado como provisional y todo en local. Sin cruce débil para esa fecha (AP-186) | `config/banks/diners/` (en borrador), adaptadores de `conciliacion-batch` (el SFTP es la carpeta local `ingestion/CarpetaLocal`), generador sintético (`scripts/datos/generar-sinteticos.sh`), panel |
| DEC-060 | Remoto: repositorio privado de GitHub del líder técnico, sin GitHub Actions; empuja e integra el líder técnico | Este repositorio |
| DEC-061 | El evaluador propio de expresiones de los packs admite, además de la lista de DEC-009, literales, listas, `and`, `or`, `not`, `in` y paréntesis; sin división y sin ejecutar código | `conciliacion-core/` (`expresiones/`), `config/` |
| DEC-062 | El panel usa Angular Material y Angular CDK 22.3.0 (MIT) en lugar de PrimeNG, que pasó a licencia comercial con clave; tema estándar ajustado por variables y sin fuentes ni iconos de Internet | `angular-workspace/` |
| DEC-075 | Preproducción de VERIS: una sola imagen `conciliacion-backend` que sirve también el panel compilado (`CONCILIACION_PANEL_RUTA`), un compose con PostgreSQL opcional y cuentas propias provisionales | `docker/backend/Dockerfile`, `docker/compose.preproduccion.yaml`, `scripts/empaquetado/`, `conciliacion-api/…/configuracion/PanelConfig.java` |
| DEC-076 | Contraseñas de las cuentas propias con Argon2id (`Argon2PasswordEncoder` dentro de `DelegatingPasswordEncoder`, parámetros mínimos de OWASP), calculado por Bouncy Castle `bcprov-jdk18on` 1.87; bloqueo por tiempo (AP-516) | `pom.xml`, `conciliacion-api/…/acceso/`, `V012__cuentas_propias.sql` |
