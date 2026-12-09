---
name: implementacion-frontend
description: Implementa o rediseña una pantalla o funcionalidad del panel Angular de la conciliación de tarjetas con la estructura, el estándar visual, las reglas y las pruebas del proyecto. Úsala al escribir código en angular-workspace/ o al ajustar una pantalla al prototipo de docs/estandar-ui/.
---

# Implementación de frontend

## Antes de escribir

1. Lee la incidencia, sus criterios, la pantalla del diseño y las operaciones del contrato que usa.
2. Si toca lo que se ve, abre su pantalla en `docs/estandar-ui/prototipo-rediseno/` y sigue [estandar-ui.md](estandar-ui.md): del prototipo se toma la composición, no los datos.
3. Si falta una operación o un campo en el contrato, **detente**: se propone en `contrato/`, con aprobación. Lo que el prototipo muestra y el contrato no trae se deja fuera y se informa (`docs/estandar-ui/plan-rediseno.md §4`).

## Al escribir

- La funcionalidad va en `features/<nombre>/`, con carga diferida y su guarda de rol; lo compartido, en `shared/`; los servicios únicos, en `core/`.
- Componentes independientes, signals para el estado, TypeScript estricto.
- **Las cifras vienen del backend**: se muestran y se formatean con los pipes de `shared/formato`; el panel no las recalcula ni las cuenta.
- Llamadas a la ruta relativa `/api/v1` con los clientes `<Recurso>Api`; tipos del contrato, sin editarlos a mano.
- **Aspecto**: solo los tokens `--conc-*` de `styles.scss`, sin colores sueltos; primero las piezas de `shared/`; el encabezado con `conc-encabezado` (una acción principal, hasta dos secundarias y el resto en «Más acciones»); los campos con `appearance="outline" subscriptSizing="dynamic"`. El detalle, en [estandar-ui.md](estandar-ui.md).
- Una pantalla nueva lleva su entrada en `core/marco/navegacion.ts` y el `data` de su ruta (`modulo`, `conPanel`).
- Textos en español de Ecuador y de usted, aunque el prototipo tutee; accesibilidad WCAG 2.2 AA, sin que el color sea la única señal; prefijo `conc` en los selectores.
- Ninguna dependencia de npm nueva sin aprobación.

## Al terminar

1. `npx ng lint`, `npx ng test --watch=false` y `npx ng build --configuration production` en verde, sin aviso del presupuesto.
2. La prueba de punta a punta con datos sintéticos (`conApiSintetica`, con `sinRespuesta` vacío), también a 400 px. Nunca contra el backend local.
3. Si cambió lo que se ve: capturas a 1440 y 400 px (`CAPTURAS=<carpeta fuera del repositorio>`), comparadas lado a lado con el prototipo.
4. Informe: archivos, pruebas y resultado, qué se aplicó del prototipo y qué se dejó fuera por el contrato.
