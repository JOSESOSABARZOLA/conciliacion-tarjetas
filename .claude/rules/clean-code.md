---
paths:
  - "conciliacion-*/src/**"
  - "angular-workspace/projects/**"
---

# Clean Code

- Nombres del dominio, en español y sin tildes: `voucher`, `lote`, `liquidacion`, `corrida`, `partida`, `sobrante`. Un concepto, un nombre.
- Funciones cortas, con una sola intención. Una clase, una responsabilidad.
- Sin código muerto, sin código comentado y sin comentarios que repitan el código. Un comentario explica por qué, no qué.
- `record` para los datos inmutables y los DTO; sin Lombok ni mapeadores automáticos: la traducción se escribe a mano.
- Errores tipados: los de negocio, como errores del dominio; los técnicos, como alertas. Nunca se silencian.
- Sin números ni textos mágicos: constantes con nombre o configuración validada.
