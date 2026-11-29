---
paths:
  - "docker/**"
  - "buildspec.yml"
  - ".dockerignore"
---

# Docker e integración continua

- **Escribir o cambiar Dockerfiles, compose compartidos o la integración continua necesita aprobación previa.**
- Las imágenes empaquetan lo ya construido y probado; no vuelven a compilar. Se construyen una vez y se promueven con la misma huella.
- Imágenes base fijadas por versión exacta y huella; nunca `latest`. Usuario sin privilegios; contenedores en UTC.
- Sin secretos en la imagen ni como argumentos de construcción.
- La imagen del backend lleva solo los YAML de los packs, nunca `samples/` ni `golden/`.
- Una red por zona de confianza; PostgreSQL nunca se publica fuera de su red; el RPA, sin acceso a la base de datos.
- `buildspec.yml` solo llama a scripts del repositorio (DEC-051). La integración continua no despliega.
- **Claude Code nunca** publica imágenes, despliega ni crea recursos en la nube.
