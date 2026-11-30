---
paths:
  - "angular-workspace/**"
---

# Panel

- Angular 22 con componentes independientes, Angular Material y Angular CDK (DEC-062) y RxJS; estado con signals; TypeScript estricto.
- Estructura `core/`, `shared/`, `features/`; una funcionalidad no importa otra.
- **El panel no recalcula cifras**: muestra las del backend. Los importes llegan como texto y se formatean, no se calculan.
- Los tipos del contrato se generan de `contrato/` y no se editan a mano. Llamadas a la ruta relativa `/api/v1`.
- Un `any` explícito necesita su justificación y la aprobación del revisor.
- Rutas con carga diferida y guardas de rol; las guardas no sustituyen a los permisos del servidor.
- Textos en español de Ecuador; accesibilidad WCAG 2.2 AA.
- Una dependencia nueva de npm necesita aprobación.
