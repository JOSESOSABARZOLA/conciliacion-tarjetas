---
paths:
  - "conciliacion-*/src/**"
  - "angular-workspace/projects/**"
---

# SOLID, donde aporta

- **Responsabilidad única:** un servicio de aplicación por componente y área; `<Area>Service` cambia datos y `<Area>QueryService` solo lee.
- **Abierto a extensión:** un liquidador nuevo es un pack y, si hace falta, un plugin de parser; nunca una rama en el núcleo.
- **Inversión de dependencias:** el núcleo declara puertos; `batch` los implementa.
- **Sin interfaces forzadas:** donde hay una sola implementación y nada indica que habrá otra, la clase es concreta. Los puertos y `ParserPlugin` sí son interfaces.
- Herencia solo cuando el modelo lo pide; se prefiere la composición.
