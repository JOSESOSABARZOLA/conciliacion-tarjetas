---
name: implementacion-backend
description: Implementa una historia o tarea del backend de la conciliación de tarjetas (núcleo, procesos, API) o un pack de liquidador, con TDD en lo monetario y respetando las capas y los puertos. Úsala al escribir código en conciliacion-core, conciliacion-batch, conciliacion-api o config/.
---

# Implementación de backend

## Antes de escribir

1. Lee la incidencia (VCTDC), sus criterios de aceptación y los requisitos que cita.
2. Ubica el componente y el módulo: el cálculo y las reglas, en `core`; servicios, persistencia, procesos y adaptadores, en `batch`; controladores, DTO, seguridad y migraciones, en `api`.
3. Si la tarea toca el contrato, una migración, golden files esperados o Docker, **detente**: necesita aprobación previa.
4. Escribe el plan técnico; si implica una decisión de diseño, preséntalo antes.

## Al escribir

- **Prueba primero en lo monetario.** Luego el código mínimo que la pasa.
- Dinero con `Money` sobre `BigDecimal`, escala 2 y `RoundingMode` explícito; fechas con el puerto `Reloj` y America/Guayaquil.
- El núcleo no conoce Spring, JPA, JDBC ni bancos; habla por sus puertos.
- `<Area>Service` cambia datos y abre la transacción; `<Area>QueryService` solo lee.
- DTO como `record` con los nombres del contrato; validación con `jakarta.validation`; errores con el modelo aprobado.
- Configuración bajo `conciliacion.`, validada al arrancar, sin valores inventados; variables nuevas también en `.env.example`.
- Registros en JSON con el identificador de corrida y de correlación, sin datos personales.
- Ninguna dependencia nueva sin aprobación.

## Un pack de liquidador

1. Carpeta `config/banks/<id>/` con `bank.yaml`, `matching.yaml`, `calculos.yaml`, `contabilizacion.yaml` y `layouts/<insumo>.yaml`.
2. Valida contra los esquemas de `config/schema/` y las comprobaciones V1 a V12; lo que la fuente no dice, `POR_CONFIRMAR`.
3. Muestras sintéticas en `samples/`; golden files en `golden/` (skill `pruebas`).
4. Nada del pack en el núcleo; un plugin de parser solo si el lector declarativo no alcanza.

## Al terminar

`mvn -B verify` en verde; documentación técnica al día; informe con archivos, pruebas, criterios cubiertos y pendientes.
