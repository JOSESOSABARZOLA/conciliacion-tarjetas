-- R__catalogos.sql — semillas repetibles (DEC-013 §2.5): marcas, motivos, acciones de auditoría, el usuario
-- SISTEMA, los 8 bancos y la cuenta del receptor de Diners. Insertan o actualizan por código: volver a aplicarlas no duplica nada.
-- Reversión: volver a la versión anterior de este archivo; Flyway la aplica de nuevo. No borra filas.
INSERT INTO marcas (codigo, nombre, tipo) VALUES
  ('VISA','Visa','MARCA'), ('MASTERCARD','Mastercard','MARCA'), ('DINERS','Diners','MARCA'),
  ('DISCOVER','Discover','MARCA'), ('AMEX','American Express','MARCA'), ('ALIA','Alia','MARCA'),
  ('PACIFICARD','Pacificard','MARCA')
ON CONFLICT (codigo) DO UPDATE SET nombre = EXCLUDED.nombre, tipo = EXCLUDED.tipo;

INSERT INTO motivos_error (codigo, nombre, grupo_v4) VALUES
  ('SIN_REGISTRO','Sin registro contable','SIN_COINCIDENCIA'),
  ('OTRO_BANCO','Registrado en otro banco','SIN_COINCIDENCIA'),
  ('VOUCHER_MAL_DIGITADO','Vale mal digitado','SIN_COINCIDENCIA'),
  ('COLISION','Más de una cuenta por cobrar posible','SIN_COINCIDENCIA'),               -- AP-271
  ('DIF_VALOR_CENTAVOS','Diferencia de valor','DIFERENCIA_VALOR'),                             -- AP-271: de cualquier importe
  ('PARTIDA_EN_VARIAS_LINEAS','Partida en varias líneas','DIFERENCIA_VALOR'),
  ('RECHAZO_BANCO','Rechazado por el liquidador','RECHAZO'),
  ('SOBRANTE_CANDIDATO','Candidato a sobrante','SOBRANTE'),
  ('OTRO','Otro','SIN_COINCIDENCIA'),
  ('FORMULA_INCUMPLIDA','Cifras del vale que no cumplen sus fórmulas','DIFERENCIA_VALOR')         -- AP-293 (D-P2 a): DIN-14
ON CONFLICT (codigo) DO UPDATE SET nombre = EXCLUDED.nombre, grupo_v4 = EXCLUDED.grupo_v4;

INSERT INTO acciones_auditoria (codigo, descripcion, evento_minimo) VALUES
  ('ARCHIVO_INGESTADO','Archivo ingresado',true), ('ARCHIVO_DUPLICADO','Intento de archivo repetido',false),
  ('ARCHIVO_ANULADO','Archivo anulado',false),
  -- AP-188 (decisión 4): validación del archivo, rechazo por tamaño y carga del reporte de BC. No están entre los
  -- eventos mínimos del diseño (ENTITY_CATALOG), así que evento_minimo queda en false
  ('ARCHIVO_VALIDADO','Archivo validado',false), ('ARCHIVO_RECHAZADO','Archivo rechazado',false),
  ('ARCHIVO_DEMASIADO_GRANDE','Archivo que supera el tamaño máximo, no guardado',false),
  ('REPORTE_ERP_CARGADO','Reporte de cuentas por cobrar de BC cargado',false),
  ('CORRIDA_INICIADA','Corrida iniciada',true), ('CORRIDA_FINALIZADA','Corrida finalizada',true),
  ('CORRIDA_CANCELADA','Corrida cancelada',true), ('CORRIDA_ANULADA','Corrida anulada',false),
  ('MATCH_CONFIRMADO','Cruce confirmado',true), ('MATCH_RECHAZADO','Cruce rechazado',true), ('MATCH_DESHECHO','Cruce deshecho',false),
  ('CRUCE_BANCARIO_CONFIRMADO','Cruce bancario confirmado',false), ('CRUCE_BANCARIO_RECHAZADO','Cruce bancario rechazado',false),
  ('CRUCE_BANCARIO_DESHECHO','Cruce bancario deshecho',false),
  ('CRUCES_BANCARIOS_CONFIRMADOS_EN_BLOQUE','Cruces bancarios confirmados en bloque',false),
  ('ERROR_CORREGIDO','Error corregido',true), ('ERROR_REPROCESADO','Error reprocesado',true), ('ERROR_DESCARTADO','Error descartado',false),
  ('SOBRANTE_DERIVADO','Sobrante derivado',true), ('SOBRANTE_DEVUELTO_A_ERRORES','Sobrante devuelto a errores',false),
  ('EXPORT_GENERADA','Archivo al ERP generado',false), ('EXPORT_ANULADA','Archivo al ERP anulado',false),
  ('CSV_DESCARGADO','Archivo al ERP descargado',true), ('DOCUMENTO_ERP_REGISTRADO','Documento del ERP registrado',true),
  ('CIERRE_APROBADO','Cierre aprobado',true), ('ALERTA_PLAZO','Alerta de plazo',true),
  ('DESCARGA_RPA_OK','Descarga correcta',false), ('DESCARGA_RPA_FALLIDA','Descarga fallida',false),
  ('DESCARGA_RPA_REINTENTADA','Descarga reintentada',false), ('PACK_DESPLEGADO','Pack desplegado',true),
  ('PARAMETROS_BORRADOR_GUARDADO','Borrador de parámetros guardado',false), ('PARAMETROS_PUBLICADOS','Parámetros publicados',false),
  ('PARAMETROS_RETIRADOS','Parámetros retirados',false),
  ('EXPORTABLE_EXCEL_GENERADO','Exportable generado',false), ('EXPORTABLE_DESCARGADO','Exportable descargado',false),
  -- PDT-03 (AP-061, 28-nov-2026)
  ('ARCHIVO_REASIGNADO','Archivo revalidado contra otro liquidador',false), ('CORRIDA_REANUDADA','Corrida reanudada',false),
  ('ERROR_RECLASIFICADO','Error reclasificado a otro banco',false), ('ERROR_AJUSTE_ACEPTADO','Ajuste de valor aceptado',false),
  ('ERROR_EN_INVESTIGACION','Error marcado para investigación',false), ('DESCARGA_RPA_RESUELTA_MANUAL','Descarga resuelta con una carga manual',false),
  -- AP-364: la analista concilia una partida en varias líneas desde la bandeja (EXC-03)
  ('ERROR_CONCILIADO_VARIAS_LINEAS','Error conciliado con las varias líneas de su cuenta por cobrar',true),
  -- DEC-075 (AP-514): las cuentas propias provisionales. El contexto nunca lleva la contraseña ni su huella
  ('USUARIO_CREADO','Usuario dado de alta',false), ('USUARIO_MODIFICADO','Usuario modificado',false),
  ('USUARIO_CLAVE_RESTABLECIDA','Contraseña temporal dada por el administrador',false),
  ('CLAVE_CAMBIADA','Contraseña cambiada por su usuario',false),
  ('CUENTA_BLOQUEADA','Cuenta bloqueada por intentos fallidos',false),
  -- AP-518: recuperación del administrador con las variables de TI, firmada por el SISTEMA
  ('ADMINISTRADOR_RECUPERADO','Administrador recuperado con una contraseña temporal de TI',false)
ON CONFLICT (codigo) DO UPDATE SET descripcion = EXCLUDED.descripcion, evento_minimo = EXCLUDED.evento_minimo;

INSERT INTO usuarios (email, nombre, rol) VALUES ('sistema@local', 'SISTEMA', 'SISTEMA')
ON CONFLICT (email) DO NOTHING;

-- Bancos (DEC-013 §2.5; AP-184). El código es el identificador del pack y de su carpeta (config/banks/<codigo>/;
-- NAMING_CONVENTIONS §8). Solo lo que confirman las fuentes; lo no confirmado lleva el valor por omisión y la marca
-- POR_CONFIRMAR, y se corrige aquí cuando VERIS lo confirme (Flyway vuelve a aplicar este archivo).
--   marcas: BUSINESS_ANALYSIS §3 y GYE-01. Internacional: Visa y Mastercard, y otras POR_CONFIRMAR. Bolivariano y
--     Produbanco: POR_CONFIRMAR, sin marcas.
--   es_receptor: Pichincha recibe lo de Diners; Guayaquil, Internacional, Pacífico y Solidario acreditan en el propio
--     banco; Produbanco recibe lo de Bolivariano. Bolivariano acredita en dos bancos: si es uno de ellos, POR_CONFIRMAR.
--   registra_factura_comision: Guayaquil sí, Diners no (R24); el resto, POR_CONFIRMAR (DOC-046 §6 n.º 12).
--   ruc: sin valor hasta que conste.
INSERT INTO bancos (codigo, nombre, es_adquirente, es_receptor, marcas, registra_factura_comision) VALUES
  ('diners',        'Diners Club',         true,  false, ARRAY['DINERS','DISCOVER','VISA','MASTERCARD'], false),
  ('guayaquil',     'Banco de Guayaquil',  true,  true,  ARRAY['AMEX','VISA','MASTERCARD'], true),
  ('internacional', 'Banco Internacional', true,  true,  ARRAY['VISA','MASTERCARD'], false),
  ('pacificard',    'Banco del Pacífico',  true,  true,  ARRAY['PACIFICARD'], false),
  ('solidario',     'Banco Solidario',     true,  true,  ARRAY['ALIA'], false),
  ('bolivariano',   'Banco Bolivariano',   true,  false, NULL, false),
  ('produbanco',    'Produbanco',          true,  true,  NULL, false),
  ('pichincha',     'Banco Pichincha',     false, true,  NULL, false)
ON CONFLICT (codigo) DO UPDATE SET nombre = EXCLUDED.nombre, es_adquirente = EXCLUDED.es_adquirente,
  es_receptor = EXCLUDED.es_receptor, marcas = EXCLUDED.marcas,
  registra_factura_comision = EXCLUDED.registra_factura_comision;

-- La cuenta del banco receptor de Diners (AP-540). Sin una cuenta registrada, la aplicación rechaza el estado de cuenta.
-- El número es solo una etiqueta: no se compara con el archivo ni entra en ningún cálculo, así que no se pide ni se
-- guarda el real. Va aquí y no en una V: los bancos los crea este archivo, que Flyway aplica después de todas las V.
-- Si el banco ya tiene una cuenta, aunque sea otra, no se añade ni se cambia nada.
-- Reversión: quitar esta sentencia no borra la cuenta. Solo el líder técnico, y solo si ningún movimiento la usa:
--   DELETE FROM cuentas_bancarias WHERE numero_cuenta = 'Pichincha – cuenta principal';
INSERT INTO cuentas_bancarias (banco_id, numero_cuenta, descripcion)
SELECT b.id, 'Pichincha – cuenta principal', 'Donde acredita Diners. Es una etiqueta, no un número de cuenta'
FROM bancos b
WHERE b.codigo = 'pichincha' AND NOT EXISTS (SELECT 1 FROM cuentas_bancarias c WHERE c.banco_id = b.id);
