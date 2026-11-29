# Confidencialidad en el repositorio

- **Ningún archivo real** de los bancos, del ERP ni del cliente entra en el repositorio, en sus pruebas ni en la integración continua. Tampoco extractos, capturas ni importes de clientes.
- Las muestras y los golden files son sintéticos o anonimizados con aprobación (conservan importes, fechas, lote, voucher y totales; sustituyen nombres, tarjetas y documentos de identidad).
- **Ninguna credencial**: ni en el código, ni en la configuración, ni en mensajes de commit, ni en la descripción de una solicitud de cambio.
- El código es propiedad del cliente y no lleva licencias propietarias.
- No se envía contenido del proyecto a servicios externos ni se publica; las búsquedas web, solo técnicas y genéricas.
- Si algo de esto aparece donde no debe: detener el trabajo, avisar al líder técnico y no borrarlo ni reescribir la historia por cuenta propia.
