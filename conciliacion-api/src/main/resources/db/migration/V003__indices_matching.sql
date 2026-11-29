-- V003__indices_matching.sql — índices de cruce de DOC-012, sin cambios; se revisan tras medir (DEC-058 p. 7).
-- Reversión: DROP INDEX de los índices de este archivo. Una migración aplicada nunca se edita.
CREATE INDEX ix_tc_voucher_lote ON transacciones_canonicas (voucher, lote) WHERE estado IN ('NORMALIZADA','NO_CUADRADA');
CREATE INDEX ix_tc_aut_voucher  ON transacciones_canonicas (autorizacion, voucher) WHERE estado IN ('NORMALIZADA','NO_CUADRADA');
CREATE INDEX ix_tc_solidario    ON transacciones_canonicas (fecha_transaccion, autorizacion, voucher) WHERE estado IN ('NORMALIZADA','NO_CUADRADA');
CREATE INDEX ix_tc_bolivariano  ON transacciones_canonicas (numero_liquidacion, fecha_transaccion, autorizacion, voucher, valor_bruto)
  WHERE estado IN ('NORMALIZADA','NO_CUADRADA');
CREATE INDEX ix_tc_valor_fecha  ON transacciones_canonicas (valor_bruto, fecha_transaccion) WHERE estado IN ('NORMALIZADA','NO_CUADRADA');
CREATE INDEX ix_tc_banco_estado ON transacciones_canonicas (banco_id, estado);
