-- V009__indices_de_consulta.sql — índices de las consultas del panel que recorren tablas enteras (AP-323, AP-357; OPT-09).
--
-- Impacto: solo añade dos índices; no toca datos, columnas ni restricciones.
--   - ix_pax_carga_lote_voucher: las otras cuentas por cobrar de la misma carga con el lote, el voucher y el valor de un
--     vale. Lo usan los cruces por confirmar (las alternas de cada cruce) y las otras del lote y voucher (SCR-009).
--     Sin él, cada consulta recorre partidas_abiertas_erp entera (REN-25, HV-13).
--   - ix_err_corte_estado_motivo: los errores de un corte por estado y motivo. Lo usan la página y la cuenta de la
--     bandeja. ix_err_corte_abiertos es parcial (solo los abiertos) y esas consultas no repiten su condición, así que
--     recorren los errores de todos los cortes (REN-22).
-- La línea base medida antes y después está en evidencias/2026-12-13_v009-indices-de-consulta.md.
-- El índice de auditoría por fecha de AP-323 (ix_aud_fecha_id) no entra: con el filtro de fecha reescrito sobre la
-- columna, la consulta ya no recorre la tabla entera y la medición no muestra el problema (punto de parada de AP-357).
--
-- Transaccional y sin CONCURRENTLY: una sola instancia que migra al arrancar, antes de atender peticiones.
--
-- Reversión (la ejecuta solo el líder técnico; no borra datos):
--   DROP INDEX IF EXISTS ix_pax_carga_lote_voucher;
--   DROP INDEX IF EXISTS ix_err_corte_estado_motivo;
--   DELETE FROM flyway_schema_history WHERE version = '9';
-- Una migración aplicada nunca se edita: se corrige con otra (una V010 con los DROP INDEX IF EXISTS, con su aprobación).

CREATE INDEX ix_pax_carga_lote_voucher ON partidas_abiertas_erp (archivo_id, lote, voucher, valor);
CREATE INDEX ix_err_corte_estado_motivo ON errores_conciliacion (corte_id, estado, motivo);
