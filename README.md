# Conciliación de tarjetas

Plataforma de conciliación automatizada de tarjetas de crédito: recibe los archivos de los liquidadores, los cruza contra las cuentas por cobrar del ERP, calcula comisiones e impuestos, clasifica errores y sobrantes, y genera el archivo hacia el ERP.

> **El sistema mueve dinero contable.** Ante la duda entre velocidad y exactitud, gana la exactitud al centavo.

## Estructura

| Carpeta | Qué contiene | Área |
|---|---|---|
| `pom.xml`, `conciliacion-core/`, `conciliacion-batch/`, `conciliacion-api/` | Backend: núcleo de dominio, procesos y servicios, API y aplicación | Backend |
| `config/` | Packs de los liquidadores y configuración común | Backend |
| `angular-workspace/` | Panel web | Frontend |
| `contrato/` | Contrato OpenAPI de la API del panel, referencia para backend y frontend | Compartido |
| `docker/` | Imágenes y compose local (por crear) | Compartido |
| `scripts/` | Tareas locales y de calidad | Compartido |
| `docs/` | Documentación técnica del código | Compartido |

## Requisitos

Java 21 (Temurin), Maven 3.9, Node.js 24 LTS, Docker con compose y Git. Detalle en [docs/desarrollo/puesta-en-marcha.md](docs/desarrollo/puesta-en-marcha.md).

## Comandos

```bash
mvn -B verify                       # backend: compila y prueba
cd angular-workspace && npm ci      # panel: instala las dependencias exactas
npx ng build --configuration production
npx ng test --watch=false
scripts/calidad/verificar-todo.sh   # todo lo anterior, como lo hará la integración continua
```

## Cómo se trabaja

Ramas, commits, solicitudes de cambio y revisión: [docs/desarrollo/flujo-de-trabajo.md](docs/desarrollo/flujo-de-trabajo.md). Nada entra en `main` sin una solicitud de cambio revisada.
