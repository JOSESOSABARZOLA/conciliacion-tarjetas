-- Histórico sintético para las campañas 3 y 5 del PROMPT 22.2 (AP-345; 12-PLAN-PRUEBAS-VOLUMEN §4.4, D-HIS de 08,
-- PRU-07). SOLO para el contenedor de prueba de Testcontainers: la prueba lo ejecuta con la conexión de quien
-- administra ese contenedor, después de comprobar que la base es la del contenedor.
--
-- Qué hace: copia un corte sintético ya conciliado por la aplicación (el «patrón») tantas veces como se pida, hacia
-- atrás en el tiempo, con cortes, fechas e ids nuevos. Cada copia lleva lo que la aplicación dejó del patrón:
--   archivos de la entrega y la carga del reporte, corte, liquidaciones, vales, partidas del reporte, corridas y sus
--   archivos, cruces, errores, sobrantes, cálculos y eventos de auditoría.
-- Qué no hace: no lee ni modifica las filas que ya existen, salvo las secuencias de los ids (nextval). No borra nada.
-- No copia exportaciones, cruces bancarios ni estados de cuenta, que el patrón no tiene. No pasa por la aplicación,
-- así que no mide la ingesta (16-INFORME §5).
--
-- Cómo queda cada copia k (1, 2, ...):
--   - fechas: las del patrón menos round(k * paso) días; las fechas dentro de «raw» no cambian;
--   - ids: nuevos, de las secuencias de cada tabla, y cada referencia apunta a la fila copiada;
--   - huellas: hash_sha256 e identidad_hash, sha256 del original con «:k», para respetar los índices únicos;
--   - número de liquidación: el original más k * 100.000.000 si es numérico; si no, con «-k» al final;
--   - partidas del reporte: no vigentes (solo la carga que haga la aplicación es vigente);
--   - corridas: sin job_instance_id, porque no se copian las tablas de Spring Batch;
--   - cortes, cruces y errores: en el estado del patrón; los cortes, ABIERTO;
--   - lote, voucher y autorización: los del patrón, como si se repitieran entre cortes;
--   - partidas sin vale de cada carga: p_sin_vale, tomadas en ciclo de las del patrón; con más de las que tiene, se
--     repiten con otro número de línea y otra identidad.
-- Las restricciones y los disparadores de la base siguen activos: lo que no respete el modelo, falla.

CREATE SCHEMA IF NOT EXISTS laboratorio;

-- La huella de la copia k de una huella del patrón (y de su repetición r, para las partidas sin vale).
CREATE OR REPLACE FUNCTION laboratorio.huella(p_original TEXT, p_copia INTEGER, p_repeticion INTEGER DEFAULT 0)
RETURNS TEXT LANGUAGE sql IMMUTABLE AS $$
  SELECT encode(sha256(convert_to(p_original || ':' || p_copia || CASE WHEN p_repeticion > 0
                                                                       THEN ':' || p_repeticion ELSE '' END,
                                  'UTF8')), 'hex')
$$;

CREATE OR REPLACE FUNCTION laboratorio.numero(p_original TEXT, p_copia INTEGER)
RETURNS TEXT LANGUAGE sql IMMUTABLE AS $$
  SELECT CASE WHEN p_original IS NULL THEN NULL
              WHEN p_original ~ '^[0-9]{1,15}$' THEN (p_original::numeric + p_copia * 100000000::numeric)::text
              ELSE p_original || '-' || p_copia END
$$;

-- Cambia el corte_id de un JSON (metadatos, contexto de auditoría) si lo trae, como texto, igual que la aplicación.
CREATE OR REPLACE FUNCTION laboratorio.con_corte(p_json JSONB, p_corte BIGINT)
RETURNS JSONB LANGUAGE sql IMMUTABLE AS $$
  SELECT CASE WHEN p_json ? 'corte_id' THEN jsonb_set(p_json, '{corte_id}', to_jsonb(p_corte::text)) ELSE p_json END
$$;

/*
 * Copia el corte p_patron como copias p_desde..p_hasta. Cada copia va en su transacción.
 *
 * p_paso_dias: días entre una copia y la siguiente, hacia atrás; al menos 1, para que cada corte empiece otro día.
 * p_sin_vale:  partidas sin vale de la carga de cada copia (las del patrón, en ciclo).
 */
CREATE OR REPLACE PROCEDURE laboratorio.copiar_corte(
  p_patron BIGINT, p_desde INTEGER, p_hasta INTEGER, p_paso_dias NUMERIC, p_sin_vale INTEGER)
LANGUAGE plpgsql
-- Sin cláusula SET: PostgreSQL no permite COMMIT en un procedimiento que la tenga. El search_path se fija abajo
AS $$
DECLARE
  k        INTEGER;
  d        INTEGER;
  dt       INTERVAL;
  v_corte  BIGINT;
  v_mes    DATE;
  v_sinv   INTEGER;
  v_lineas INTEGER;
BEGIN
  IF current_setting('laboratorio.contenedor', true) IS DISTINCT FROM 'si' THEN
    RAISE EXCEPTION 'Solo en el contenedor de prueba: la prueba marca la sesión con laboratorio.contenedor = si';
  END IF;
  -- Para toda la sesión de la prueba: un SET LOCAL se perdería en el primer COMMIT
  PERFORM set_config('search_path', 'conciliacion, pg_temp', false);
  IF p_paso_dias < 1 OR p_desde < 1 OR p_hasta < p_desde OR p_sin_vale < 0 THEN
    RAISE EXCEPTION 'Parámetros no válidos';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM corridas WHERE corte_id = p_patron AND tipo = 'CONCILIACION' AND estado = 'COMPLETADA') THEN
    RAISE EXCEPTION 'El corte % no tiene una conciliación completada', p_patron;
  END IF;

  FOR k IN p_desde .. p_hasta LOOP
    d  := round(k * p_paso_dias)::integer;
    dt := make_interval(days => d);

    IF EXISTS (SELECT 1 FROM cortes c JOIN cortes p ON p.id = p_patron
                WHERE c.banco_id = p.banco_id AND c.fecha_desde = p.fecha_desde - d) THEN
      RAISE EXCEPTION 'Ya hay un corte que empieza el día de la copia %', k;
    END IF;

    -- Lo que se copia del patrón, con su id nuevo
    CREATE TEMP TABLE m_archivos ON COMMIT DROP AS
      WITH entrega AS (
             SELECT id, archivo_padre_id FROM archivos_ingestados WHERE metadatos->>'corte_id' = p_patron::text),
           de_corridas AS (
             SELECT carga_reporte_id AS id FROM corridas WHERE corte_id = p_patron AND carga_reporte_id IS NOT NULL
             UNION SELECT ca.archivo_id FROM corrida_archivos ca JOIN corridas c ON c.id = ca.corrida_id
                    WHERE c.corte_id = p_patron)
      SELECT id AS viejo, nextval(pg_get_serial_sequence('conciliacion.archivos_ingestados', 'id')) AS nuevo
        FROM (SELECT id FROM entrega UNION SELECT archivo_padre_id FROM entrega WHERE archivo_padre_id IS NOT NULL
              UNION SELECT id FROM de_corridas) a;
    ALTER TABLE m_archivos ADD PRIMARY KEY (viejo);

    CREATE TEMP TABLE m_liq ON COMMIT DROP AS
      SELECT id AS viejo, nextval(pg_get_serial_sequence('conciliacion.liquidaciones', 'id')) AS nuevo
        FROM liquidaciones WHERE corte_id = p_patron;
    ALTER TABLE m_liq ADD PRIMARY KEY (viejo);

    CREATE TEMP TABLE m_tc ON COMMIT DROP AS
      SELECT id AS viejo, nextval(pg_get_serial_sequence('conciliacion.transacciones_canonicas', 'id')) AS nuevo
        FROM transacciones_canonicas WHERE corte_id = p_patron;
    ALTER TABLE m_tc ADD PRIMARY KEY (viejo);

    CREATE TEMP TABLE m_corridas ON COMMIT DROP AS
      SELECT id AS viejo, nextval(pg_get_serial_sequence('conciliacion.corridas', 'id')) AS nuevo
        FROM corridas WHERE corte_id = p_patron;
    ALTER TABLE m_corridas ADD PRIMARY KEY (viejo);

    -- Las partidas de las cargas del patrón: todas las que tienen cruce, y las demás (sin vale) aparte
    CREATE TEMP TABLE m_pax ON COMMIT DROP AS
      SELECT x.id AS viejo, nextval(pg_get_serial_sequence('conciliacion.partidas_abiertas_erp', 'id')) AS nuevo
        FROM partidas_abiertas_erp x JOIN m_archivos a ON a.viejo = x.archivo_id
       WHERE EXISTS (SELECT 1 FROM matches m JOIN m_tc t ON t.viejo = m.transaccion_id WHERE m.partida_erp_id = x.id);
    ALTER TABLE m_pax ADD PRIMARY KEY (viejo);

    CREATE TEMP TABLE m_match ON COMMIT DROP AS
      SELECT m.id AS viejo, nextval(pg_get_serial_sequence('conciliacion.matches', 'id')) AS nuevo
        FROM matches m JOIN m_tc t ON t.viejo = m.transaccion_id;
    ALTER TABLE m_match ADD PRIMARY KEY (viejo);
    IF EXISTS (SELECT 1 FROM matches x JOIN m_match m ON m.viejo = x.id
                WHERE NOT EXISTS (SELECT 1 FROM m_pax p WHERE p.viejo = x.partida_erp_id)) THEN
      RAISE EXCEPTION 'Un cruce del corte % apunta a una partida de otra carga: el patrón no sirve', p_patron;
    END IF;

    CREATE TEMP TABLE m_err ON COMMIT DROP AS
      SELECT id AS viejo, nextval(pg_get_serial_sequence('conciliacion.errores_conciliacion', 'id')) AS nuevo
        FROM errores_conciliacion WHERE corte_id = p_patron;
    ALTER TABLE m_err ADD PRIMARY KEY (viejo);

    CREATE TEMP TABLE m_sob ON COMMIT DROP AS
      SELECT s.id AS viejo, nextval(pg_get_serial_sequence('conciliacion.sobrantes', 'id')) AS nuevo
        FROM sobrantes s JOIN m_tc t ON t.viejo = s.transaccion_id;
    ALTER TABLE m_sob ADD PRIMARY KEY (viejo);

    -- Corte, primero: los metadatos de los archivos llevan su id
    INSERT INTO cortes (banco_id, fecha_desde, fecha_hasta, estado, aprobado_por, aprobado_at, version_fila,
                        created_at, updated_at)
    SELECT banco_id, fecha_desde - d, fecha_hasta - d, 'ABIERTO', NULL, NULL, 0, created_at - dt, updated_at - dt
      FROM cortes WHERE id = p_patron
    RETURNING id INTO v_corte;

    -- Archivos: la entrega, sus Excel y la carga del reporte
    INSERT INTO archivos_ingestados (id, banco_id, bank_pack_id, tipo, origen, descarga_rpa_id, nombre_original,
                                     ruta_almacen, hash_sha256, tamano_bytes, archivo_padre_id, estado, error_detalle,
                                     total_registros, total_monto, metadatos, recibido_at, procesado_at, created_by,
                                     version_fila, updated_at)
    OVERRIDING SYSTEM VALUE
    SELECT a.nuevo, x.banco_id, x.bank_pack_id, x.tipo, x.origen, x.descarga_rpa_id, x.nombre_original,
           x.ruta_almacen, laboratorio.huella(x.hash_sha256, k), x.tamano_bytes, pa.nuevo, x.estado, x.error_detalle,
           x.total_registros, x.total_monto, laboratorio.con_corte(x.metadatos, v_corte), x.recibido_at - dt, x.procesado_at - dt, x.created_by,
           x.version_fila, x.updated_at - dt
      FROM archivos_ingestados x JOIN m_archivos a ON a.viejo = x.id
      LEFT JOIN m_archivos pa ON pa.viejo = x.archivo_padre_id;

    -- Liquidaciones
    INSERT INTO liquidaciones (id, banco_id, archivo_id, corte_id, numero_liquidacion, codigo_establecimiento, marca,
                               fecha_corte, fecha_pago_teorica, fecha_pago_real, total_bruto, total_comision,
                               total_iva, total_renta, total_neto, estado, version_fila, created_at, updated_at)
    OVERRIDING SYSTEM VALUE
    SELECT l.nuevo, x.banco_id, a.nuevo, v_corte, laboratorio.numero(x.numero_liquidacion, k),
           x.codigo_establecimiento, x.marca, x.fecha_corte - d, x.fecha_pago_teorica - d, x.fecha_pago_real - d,
           x.total_bruto, x.total_comision, x.total_iva, x.total_renta, x.total_neto, x.estado, x.version_fila,
           x.created_at - dt, x.updated_at - dt
      FROM liquidaciones x JOIN m_liq l ON l.viejo = x.id JOIN m_archivos a ON a.viejo = x.archivo_id;

    -- Vales, con sus particiones mensuales
    FOR v_mes IN SELECT DISTINCT date_trunc('month', fecha_transaccion - d)::date
                   FROM transacciones_canonicas WHERE corte_id = p_patron LOOP
      PERFORM fn_asegurar_particion_mensual('transacciones_canonicas', v_mes);
    END LOOP;
    INSERT INTO transacciones_canonicas (id, archivo_id, banco_id, liquidacion_id, corte_id, bank_pack_id, nro_linea,
                                         lote, referencia, autorizacion, voucher, numero_liquidacion,
                                         fecha_transaccion, fecha_proceso, valor_bruto, valor_neto,
                                         codigo_establecimiento, codigo_comercio, sede, marca, marca_reclasificada,
                                         estado, es_rechazo, causal_rechazo, archivo_complemento_id, complemento,
                                         hash_linea, raw, valores_originales, banco_reclasificado_id, version_fila,
                                         created_at, updated_at)
    OVERRIDING SYSTEM VALUE
    SELECT t.nuevo, a.nuevo, x.banco_id, l.nuevo, v_corte, x.bank_pack_id, x.nro_linea,
           x.lote, x.referencia, x.autorizacion, x.voucher, laboratorio.numero(x.numero_liquidacion, k),
           x.fecha_transaccion - d, x.fecha_proceso - d, x.valor_bruto, x.valor_neto,
           x.codigo_establecimiento, x.codigo_comercio, x.sede, x.marca, x.marca_reclasificada,
           x.estado, x.es_rechazo, x.causal_rechazo, ac.nuevo, x.complemento,
           x.hash_linea, x.raw, x.valores_originales, x.banco_reclasificado_id, x.version_fila,
           x.created_at - dt, x.updated_at - dt
      FROM transacciones_canonicas x JOIN m_tc t ON t.viejo = x.id
      JOIN m_archivos a ON a.viejo = x.archivo_id
      LEFT JOIN m_liq l ON l.viejo = x.liquidacion_id
      LEFT JOIN m_archivos ac ON ac.viejo = x.archivo_complemento_id;

    -- Partidas del reporte: las que tienen cruce, una vez
    INSERT INTO partidas_abiertas_erp (id, archivo_id, banco_id, nro_linea, lote, referencia, autorizacion, voucher,
                                       fecha, valor, sede, asiento_erp, perfil_contable, moneda, fecha_vencimiento,
                                       departamento, texto_transaccion, marca, cuenta_ruc_liquidador, forma_pago,
                                       aprobado_caja, documento_factura, medio_pago, es_manual_reclasificacion,
                                       excluida_por_perfil, valores_originales, identidad_hash, identidad_regla,
                                       identidad_unica, vigente, raw, created_at, updated_at)
    OVERRIDING SYSTEM VALUE
    SELECT p.nuevo, a.nuevo, x.banco_id, x.nro_linea, x.lote, x.referencia, x.autorizacion, x.voucher,
           x.fecha - d, x.valor, x.sede, x.asiento_erp, x.perfil_contable, x.moneda, x.fecha_vencimiento - d,
           x.departamento, x.texto_transaccion, x.marca, x.cuenta_ruc_liquidador, x.forma_pago,
           x.aprobado_caja, x.documento_factura, x.medio_pago, x.es_manual_reclasificacion,
           x.excluida_por_perfil, x.valores_originales, laboratorio.huella(x.identidad_hash, k), x.identidad_regla,
           x.identidad_unica, false, x.raw, x.created_at - dt, x.updated_at - dt
      FROM partidas_abiertas_erp x JOIN m_pax p ON p.viejo = x.id JOIN m_archivos a ON a.viejo = x.archivo_id;

    -- Las sin vale: p_sin_vale, en ciclo; la repetición r > 0 lleva otro número de línea y otra identidad
    SELECT count(*) FILTER (WHERE NOT EXISTS (SELECT 1 FROM m_pax p WHERE p.viejo = x.id)),
           coalesce(max(x.nro_linea), 0)
      INTO v_sinv, v_lineas
      FROM partidas_abiertas_erp x JOIN m_archivos a ON a.viejo = x.archivo_id;
    IF v_sinv > 0 AND p_sin_vale > 0 THEN
      INSERT INTO partidas_abiertas_erp (archivo_id, banco_id, nro_linea, lote, referencia, autorizacion, voucher,
                                         fecha, valor, sede, asiento_erp, perfil_contable, moneda, fecha_vencimiento,
                                         departamento, texto_transaccion, marca, cuenta_ruc_liquidador, forma_pago,
                                         aprobado_caja, documento_factura, medio_pago, es_manual_reclasificacion,
                                         excluida_por_perfil, valores_originales, identidad_hash, identidad_regla,
                                         identidad_unica, vigente, raw, created_at, updated_at)
      SELECT a.nuevo, x.banco_id, x.nro_linea + s.r * v_lineas, x.lote, x.referencia, x.autorizacion, x.voucher,
             x.fecha - d, x.valor, x.sede, x.asiento_erp, x.perfil_contable, x.moneda, x.fecha_vencimiento - d,
             x.departamento, x.texto_transaccion, x.marca, x.cuenta_ruc_liquidador, x.forma_pago,
             x.aprobado_caja, x.documento_factura, x.medio_pago, x.es_manual_reclasificacion,
             x.excluida_por_perfil, x.valores_originales, laboratorio.huella(x.identidad_hash, k, s.r),
             x.identidad_regla, x.identidad_unica, false, x.raw, x.created_at - dt, x.updated_at - dt
        FROM (SELECT x.*, row_number() OVER (ORDER BY x.id) - 1 AS orden
                FROM partidas_abiertas_erp x JOIN m_archivos a ON a.viejo = x.archivo_id
               WHERE NOT EXISTS (SELECT 1 FROM m_pax p WHERE p.viejo = x.id)) x
        JOIN m_archivos a ON a.viejo = x.archivo_id
        JOIN (SELECT i, i / v_sinv AS r, i % v_sinv AS orden FROM generate_series(0, p_sin_vale - 1) i) s
          ON s.orden = x.orden;
    END IF;

    -- Corridas y sus archivos
    INSERT INTO corridas (id, banco_id, bank_pack_id, pack_version, git_commit, pack_hash, schema_version,
                          parametros_version_id, parametros_hash, carga_reporte_id, corte_id, tipo, corrida_origen_id,
                          liquidacion_id, resultados, estado, iniciada_at, finalizada_at, created_by, job_instance_id,
                          version_fila, updated_at)
    OVERRIDING SYSTEM VALUE
    SELECT c.nuevo, x.banco_id, x.bank_pack_id, x.pack_version, x.git_commit, x.pack_hash, x.schema_version,
           x.parametros_version_id, x.parametros_hash, a.nuevo, v_corte, x.tipo, o.nuevo,
           l.nuevo, x.resultados, x.estado, x.iniciada_at - dt, x.finalizada_at - dt, x.created_by, NULL,
           x.version_fila, x.updated_at - dt
      FROM corridas x JOIN m_corridas c ON c.viejo = x.id
      LEFT JOIN m_archivos a ON a.viejo = x.carga_reporte_id
      LEFT JOIN m_corridas o ON o.viejo = x.corrida_origen_id
      LEFT JOIN m_liq l ON l.viejo = x.liquidacion_id
     ORDER BY x.id;

    INSERT INTO corrida_archivos (corrida_id, archivo_id, created_at)
    SELECT c.nuevo, a.nuevo, x.created_at - dt
      FROM corrida_archivos x JOIN m_corridas c ON c.viejo = x.corrida_id JOIN m_archivos a ON a.viejo = x.archivo_id;

    -- Cruces
    INSERT INTO matches (id, transaccion_id, partida_erp_id, identidad_hash, tipo, regla_aplicada, bank_pack_id,
                         corrida_id, diferencia_valor, estado, confirmado_por, confirmado_at, rechazado_por,
                         rechazado_at, deshecho_por, deshecho_at, version_fila, created_at, updated_at)
    OVERRIDING SYSTEM VALUE
    SELECT m.nuevo, t.nuevo, p.nuevo, laboratorio.huella(x.identidad_hash, k), x.tipo, x.regla_aplicada,
           x.bank_pack_id, c.nuevo, x.diferencia_valor, x.estado, x.confirmado_por, x.confirmado_at - dt,
           x.rechazado_por, x.rechazado_at - dt, x.deshecho_por, x.deshecho_at - dt, x.version_fila,
           x.created_at - dt, x.updated_at - dt
      FROM matches x JOIN m_match m ON m.viejo = x.id
      JOIN m_tc t ON t.viejo = x.transaccion_id
      JOIN m_pax p ON p.viejo = x.partida_erp_id
      LEFT JOIN m_corridas c ON c.viejo = x.corrida_id;

    -- Errores y sobrantes
    INSERT INTO errores_conciliacion (id, transaccion_id, origen, corrida_id, ciclo_id, corte_id, motivo, detalle,
                                      candidatos, justificacion, estado, intentos_reproceso, ultimo_reproceso_at,
                                      resuelto_match_id, asignado_a, resuelto_por, version_fila, created_at,
                                      updated_at, resuelto_at)
    OVERRIDING SYSTEM VALUE
    SELECT e.nuevo, t.nuevo, x.origen, c.nuevo, l.nuevo, v_corte, x.motivo, x.detalle,
           x.candidatos, x.justificacion, x.estado, x.intentos_reproceso, x.ultimo_reproceso_at - dt,
           m.nuevo, x.asignado_a, x.resuelto_por, x.version_fila, x.created_at - dt,
           x.updated_at - dt, x.resuelto_at - dt
      FROM errores_conciliacion x JOIN m_err e ON e.viejo = x.id
      JOIN m_tc t ON t.viejo = x.transaccion_id
      LEFT JOIN m_corridas c ON c.viejo = x.corrida_id
      LEFT JOIN m_liq l ON l.viejo = x.ciclo_id
      LEFT JOIN m_match m ON m.viejo = x.resuelto_match_id;

    INSERT INTO sobrantes (id, transaccion_id, origen, corrida_id, error_id, banco_liquidador_id, texto_transaccion,
                           valor, estado, reclamo_detalle, version_fila, created_at, updated_at)
    OVERRIDING SYSTEM VALUE
    SELECT s.nuevo, t.nuevo, x.origen, c.nuevo, e.nuevo, x.banco_liquidador_id, x.texto_transaccion,
           x.valor, x.estado, x.reclamo_detalle, x.version_fila, x.created_at - dt, x.updated_at - dt
      FROM sobrantes x JOIN m_sob s ON s.viejo = x.id
      JOIN m_tc t ON t.viejo = x.transaccion_id
      LEFT JOIN m_corridas c ON c.viejo = x.corrida_id
      LEFT JOIN m_err e ON e.viejo = x.error_id;

    -- Cálculos de las corridas del patrón
    INSERT INTO calculos (transaccion_id, liquidacion_id, concepto, base, tasa, valor, bank_pack_id, corrida_id, regla,
                          vigente, created_at, updated_at)
    SELECT t.nuevo, l.nuevo, x.concepto, x.base, x.tasa, x.valor, x.bank_pack_id, c.nuevo, x.regla,
           x.vigente, x.created_at - dt, x.updated_at - dt
      FROM calculos x JOIN m_corridas c ON c.viejo = x.corrida_id
      LEFT JOIN m_tc t ON t.viejo = x.transaccion_id
      LEFT JOIN m_liq l ON l.viejo = x.liquidacion_id;

    -- Auditoría de lo copiado, con su registro y su corte nuevos
    INSERT INTO auditoria (usuario_id, accion, tabla, registro_id, antes, despues, contexto, created_at)
    SELECT x.usuario_id, x.accion, x.tabla, n.nuevo, laboratorio.con_corte(x.antes, v_corte),
           laboratorio.con_corte(x.despues, v_corte), laboratorio.con_corte(x.contexto, v_corte), x.created_at - dt
      FROM auditoria x
      JOIN (SELECT 'archivos_ingestados' AS tabla, viejo, nuevo FROM m_archivos
            UNION ALL SELECT 'corridas', viejo, nuevo FROM m_corridas
            UNION ALL SELECT 'matches', viejo, nuevo FROM m_match
            UNION ALL SELECT 'errores_conciliacion', viejo, nuevo FROM m_err
            UNION ALL SELECT 'sobrantes', viejo, nuevo FROM m_sob
            UNION ALL SELECT 'cortes', p_patron, v_corte) n
        ON n.tabla = x.tabla AND n.viejo = x.registro_id
     ORDER BY x.id;

    COMMIT;
    RAISE NOTICE 'Copia % del corte %: corte %, % días antes', k, p_patron, v_corte, d;
  END LOOP;
END $$;
