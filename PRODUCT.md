# Product

<!-- impeccable:product-schema 1 -->

Registro del producto para el skill Impeccable. Recoge solo hechos confirmados por el líder técnico en la entrevista de `init` del 19-dic-2026 (AP-447) o tomados de documentos ya aprobados, con su cita. Lo que no está decidido se marca **POR_CONFIRMAR**. Clasificación: C1.

## Platform

web

## Users

**Usuaria principal: la analista de conciliación** (rol `ANALISTA`). Hoy son tres analistas, cada una a cargo de sus liquidadores. Su trabajo es **cerrar el corte de cada liquidador**: semanal en Diners y diario en Banco de Guayaquil. Para cerrarlo revisa solo las excepciones (errores, cruces débiles y sobrantes), lanza reprocesos, genera el archivo para el ERP y registra el número de documento. Hoy investiga a mano entre 100 y 400 «sin coincidencia» por corrida y espera horas a un robot que no se puede detener. Lo que necesita del panel es ver qué falta, por qué y qué hacer, tratar en lote y no esperar sin saber.

Públicos secundarios:
- **Contadora** (`CONTADORA`): hace todo lo de la analista, aprueba el cierre del corte (es la única que puede) y ve la auditoría completa. Necesita ver en un solo lugar qué espera su aprobación y si el corte cuadra.
- **Auditor** (`AUDITOR`): solo lectura. Necesita llegar desde cualquier resultado a su origen. Todavía no tiene una persona ni un área designada (G-30).
- **Administrador** (`ADMIN`): usuarios y parámetros de negocio. Sus pantallas corresponden a hitos posteriores.

Los roles son una propuesta del diseño, en estado provisional, porque la V4 no los define. Fuentes: perfiles del UX-01 (AP-416), `ACTORS_AND_ROLES.md` y las guardas del panel.

## Product Purpose

Plataforma de conciliación automatizada de tarjetas de crédito de VERIS para siete liquidadores: Bolivariano, Diners, Guayaquil, Internacional, Pacificard, Produbanco y Solidario (`config/banks/`). Recibe los archivos de los liquidadores, los cruza contra las cuentas por cobrar del ERP y contra el estado de cuenta bancario, calcula comisiones e impuestos, clasifica los errores y los sobrantes, y genera el archivo que entra a Business Central. El destino contable recibe archivos, no una integración en línea.

**Éxito:** la analista cierra cada corte revisando solo lo que exige una decisión de una persona. Las cifras cuadran al centavo y queda evidencia de todo lo decidido.

## Positioning

Confirmado por el líder técnico como lo que distingue al producto y lo que todo diseño futuro debe respetar:

1. **Las cifras se demuestran.** La ecuación de control se ve siempre, también cuando el corte cuadra. La tolerancia es cero, al centavo. El panel muestra las cifras del servidor, nunca las recalcula, y no rellena lo que no llega.
2. **Todo tiene rastro hasta su origen.** Desde cualquier vale, error o cifra se llega al archivo y a la fila de donde salió («el registro tal como llegó en el archivo»). Lo generado lleva su huella SHA-256.
3. **Una persona decide lo dudoso.** El sistema propone y la persona confirma. Ningún cruce débil ni ninguna diferencia se aceptan sin la confirmación de una persona, y las decisiones irreversibles piden un motivo, que queda en la historia.
4. **No es una copia del robot.** Es un motor nuevo que reemplaza al robot actual. El robot es la referencia del proceso de hoy, no la especificación: el producto debe hacerlo mejor.

## Operating Context

- **El corte** es la unidad de trabajo y pasa por cuatro etapas: preparar, decidir con el banco, conciliar con las cuentas por cobrar y cerrar (DEC-064). Cada etapa tiene una sola acción principal.
- **Los insumos** de cada corte son tres: la liquidación del liquidador, las cuentas por cobrar del ERP y el estado de cuenta bancario. Llegan por la recepción automática (SFTP) o por carga manual.
- **Las corridas** son las ejecuciones sobre un corte (preparar o conciliar) y se ven con su avance real.
- **La analista viene de Excel.** Toda tabla se exporta a Excel con los filtros aplicados, y la ecuación de control está a la vista para que pueda compararla con su método durante la transición.
- **Las salidas** son el archivo para el ERP (cuentas por cobrar), los exportables de consulta y el histórico. La auditoría registra quién hizo qué y cuándo.
- Se trabaja en computadoras de oficina, con datos contables densos.

## Capabilities and Constraints

- **El contrato manda.** El panel consume la API definida en `contrato/` y muestra las cifras de sus respuestas. El rediseño puede pedir cambios de contrato, pero cada diferencia del YAML se aprueba por separado (AP-414).
- **Los permisos los fijan los roles.** El auditor no modifica nada. El backend mantiene la vista previa y la descarga del archivo para el ERP solo para los roles que operan (UXD-9).
- **El lenguaje** es el del glosario (DEC-001): por ejemplo, «Vale», «Corte», «Liquidador», «Cruce débil» y «Sobrante». El trato es de usted. Los textos visibles explican qué pasó, por qué y qué hacer, en lenguaje contable, sin códigos internos (DEC-, CA-, AP-), nombres de tabla ni bytes. Hay un catálogo único de estados.
- **Lo irreversible se confirma y se justifica.** Descartar, rechazar, anular y aceptar una diferencia explican su consecuencia y piden un motivo obligatorio.
- **Datos:** el trabajo de diseño, las capturas y las pruebas usan solo datos sintéticos (`sinteticos-local/` y la API sintética de las pruebas de punta a punta). Ningún dato real entra al repositorio, a las capturas ni a servicios externos.
- **POR_CONFIRMAR o fuera del alcance actual:**
  - la aprobación del cierre por la contadora: no tiene acción ni backend (UXA-16);
  - cancelar una corrida en curso;
  - la publicación de parámetros y la gestión de usuarios (hitos posteriores);
  - el formato de otras cuentas por pagar en el archivo para el ERP (UXA-34);
  - la consulta del auditor al archivo para el ERP: el diseño está aprobado, la implementación no (UXD-9);
  - la validación con usuarias reales, que coordina el líder técnico con VERIS (UXD-11).

## Brand Commitments

- **Nombre visible del producto:** «Conciliación de tarjetas».
- **Identidad provisional (UXD-14):** se usan el logotipo público de VERIS en PNG y sus colores hasta que VERIS entregue su guía de marca (Q-61). **No se crea una identidad propia.** Los valores visuales concretos los documenta `DESIGN.md`, no este archivo.
- **Voz:** español, trato de usted, lenguaje contable y directo.

## Evidence on Hand

- **Datos sintéticos:** los casos de `sinteticos-local/` y la API sintética de las pruebas de punta a punta del panel (`angular-workspace/e2e/`).
- **Documentación aprobada del rediseño** (UX-00 a UX-06): está en el espacio de trabajo del proyecto, fuera de este repositorio, con clasificación C2.
- **Lo que no existe y no se debe inventar:** testimonios, métricas de uso, resultados de validación con usuarias, la guía de marca de VERIS y ninguna cifra de ahorro o rendimiento distinta de las medidas y documentadas.

## Product Principles

1. **La tarea del cierre primero.** Cada pantalla existe para que la analista termine una tarea del cierre del corte. Lo que no ayuda a terminarla va después (AP-415).
2. **Las cifras se demuestran, no se suponen.** Cuadrar al centavo se muestra con su ecuación; nada se recalcula ni se rellena en el panel.
3. **Del resultado al origen.** Todo objeto lleva a su origen y a su destino en pocos pasos.
4. **El sistema propone y la persona decide.** Lo dudoso o irreversible pasa por una persona, con su motivo.
5. **Mejor que el proceso de hoy.** El robot y el Excel describen el proceso actual. El producto lo mejora, no lo copia.

## Accessibility & Inclusion

- **Norma del panel:** WCAG 2.2 AA completa (UXD-13). Incluye teclado completo, foco visible y nunca tapado, estados con icono y texto (nunca solo con color), uso con lector de pantalla y reflujo sin pérdida a 320 px.
- **Tiempo de sesión (2.2.1):** el aviso de sesión del panel cumple siempre que el servidor mantenga una sesión de 30 minutos.
