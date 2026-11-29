-- V004__privilegios.sql — permisos uno a uno de los roles de la aplicación y de lectura (DEC-013 §2.3).
-- Reversión: REVOKE de los permisos de este archivo. Una migración aplicada nunca se edita.
GRANT USAGE ON SCHEMA conciliacion TO conciliacion_app, conciliacion_lectura;

-- Aplicación: leer, insertar y actualizar
GRANT SELECT, INSERT, UPDATE ON
  usuarios, bancos, cuentas_bancarias, archivos_ingestados, descargas_rpa, cortes, liquidaciones,
  transacciones_canonicas, partidas_abiertas_erp, parametros_banco, parametros_banco_version,
  corridas, matches, errores_conciliacion, sobrantes, calculos, exportaciones_erp, exportacion_detalle,
  facturas_comision_sri, cruces_bancarios
TO conciliacion_app;
-- Estado de cuenta: solo su estado de conciliación (R19)
GRANT SELECT, INSERT ON partidas_estado_cuenta TO conciliacion_app;
GRANT UPDATE (estado_conciliacion) ON partidas_estado_cuenta TO conciliacion_app;
-- Solo inserción
GRANT SELECT, INSERT ON bank_packs, auditoria, corrida_archivos, exportables_excel,
  cruce_bancario_liquidaciones, cruce_bancario_partidas TO conciliacion_app;
-- Catálogos: solo lectura (los mantienen las semillas)
GRANT SELECT ON marcas, motivos_error, acciones_auditoria, v_historico_corridas TO conciliacion_app;
GRANT EXECUTE ON FUNCTION fn_asegurar_particion_mensual(TEXT, DATE) TO conciliacion_app;

-- Lectura: solo consulta
GRANT SELECT ON ALL TABLES IN SCHEMA conciliacion TO conciliacion_lectura;
