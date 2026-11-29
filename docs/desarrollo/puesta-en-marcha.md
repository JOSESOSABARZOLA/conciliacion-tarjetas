# Puesta en marcha

## Requisitos

| Herramienta | Versión | Para qué |
|---|---|---|
| Java | 21, distribución Temurin | Backend |
| Maven | 3.9 | Backend |
| Node.js | 24 LTS (desde 24.15) | Panel; `package.json` lo exige en `engines` |
| Docker con compose | Actual | Base de datos local y pruebas con Testcontainers |
| Git | Actual | — |
| Gitleaks | La que fije el equipo | Buscar secretos antes de cada commit (recomendado) |

Sistema de trabajo del equipo: Linux. Las versiones exactas de las dependencias están en `pom.xml` y en `angular-workspace/package.json` y `package-lock.json`.

## Primer día

```bash
git clone <remoto> conciliacion-tarjetas      # cuando exista el remoto
cd conciliacion-tarjetas
cp .env.example .env                           # solo valores locales; nunca credenciales reales
scripts/calidad/verificar-todo.sh              # backend y panel: construye y prueba
```

## Backend

```bash
mvn -B verify                                       # compila, prueba y empaqueta
mvn -pl conciliacion-api spring-boot:run            # arranca la aplicación (sin base de datos todavía)
```

## Panel

```bash
cd angular-workspace
npm ci                                  # instala exactamente lo del archivo de bloqueo
npx ng serve                            # servidor de desarrollo
npx ng build --configuration production
npx ng test --watch=false               # pruebas unitarias (Vitest)
```

Cuatro dependencias de la construcción (`esbuild`, `lmdb`, `@parcel/watcher`, `msgpackr-extract`) piden ejecutar scripts de instalación. No están aprobados y no hacen falta: la construcción y las pruebas pasan sin ellos.
