---
name: docker
description: Escribe o cambia Dockerfiles, archivos de compose o buildspec.yml de la conciliación de tarjetas con las reglas del proyecto, solo con la aprobación previa del líder técnico. Úsala para trabajo de contenedores o de integración continua.
---

# Docker e integración continua

1. **Comprueba la aprobación previa.** Sin ella, propón y detente.
2. **Imágenes:** `conciliacion-backend` (el ejecutable de `mvn verify` y los YAML de los packs, sin `samples/` ni `golden/`), `conciliacion-panel` (la salida de `ng build`) y, en el Hito 3, `conciliacion-rpa`. Bases fijadas por versión y huella; usuario sin privilegios; `TZ=UTC`; sin secretos ni argumentos de construcción con secretos; etiquetas OCI de versión y de commit.
3. **Compose:** redes por zona de confianza (exposición, aplicación, datos, salida, descarga); volúmenes con nombre; salud de cada servicio; puertos locales solo en `127.0.0.1`; una sola instancia del backend.
4. **Integración continua:** `buildspec.yml` solo llama a scripts del repositorio; los análisis corren sin secretos; no despliega.
5. **Nunca** publicar imágenes, desplegar ni crear recursos en la nube: se preparan los comandos para el líder técnico.
