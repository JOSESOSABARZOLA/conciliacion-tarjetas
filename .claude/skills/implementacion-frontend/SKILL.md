---
name: implementacion-frontend
description: Implementa una pantalla o funcionalidad del panel Angular de la conciliación de tarjetas con la estructura, las reglas y las pruebas del proyecto. Úsala al escribir código en angular-workspace/.
---

# Implementación de frontend

## Antes de escribir

1. Lee la incidencia, sus criterios, la pantalla del diseño y las operaciones del contrato que usa.
2. Si falta una operación o un campo en el contrato, **detente**: se propone en `contrato/`, con aprobación.

## Al escribir

- La funcionalidad va en `features/<nombre>/`, con carga diferida y su guarda de rol; lo compartido, en `shared/`; los servicios únicos, en `core/`.
- Componentes independientes, signals para el estado, TypeScript estricto.
- **Las cifras vienen del backend**: se muestran y se formatean, nunca se recalculan.
- Llamadas a la ruta relativa `/api/v1` con los clientes `<Recurso>Api`; tipos del contrato, sin editarlos a mano.
- Textos en español de Ecuador; accesibilidad WCAG 2.2 AA; prefijo `conc` en los selectores.
- Ninguna dependencia de npm nueva sin aprobación.

## Al terminar

`npx ng build --configuration production` y `npx ng test --watch=false` en verde; prueba de punta a punta si la tarea la pide; informe.
