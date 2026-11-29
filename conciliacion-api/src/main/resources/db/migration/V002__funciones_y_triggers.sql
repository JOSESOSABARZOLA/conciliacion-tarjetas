-- V002__funciones_y_triggers.sql — funciones y triggers del modelo (DEC-012, DEC-058).
-- Reversión: DROP TRIGGER y DROP FUNCTION de los objetos de este archivo, en orden inverso. En un ambiente
-- compartido es N3. Una migración aplicada nunca se edita: se corrige con otra.
-- ---------- Marca de modificación (PMD-11, PMD-07) ----------
CREATE FUNCTION fn_marca_modificacion() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  NEW.updated_at   := now();
  NEW.version_fila := OLD.version_fila + 1;
  RETURN NEW;
END $$;

CREATE FUNCTION fn_marca_actualizacion() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  NEW.updated_at := now();
  RETURN NEW;
END $$;

DO $$
DECLARE t TEXT;
BEGIN
  FOREACH t IN ARRAY ARRAY['usuarios','bancos','cuentas_bancarias','archivos_ingestados','descargas_rpa','cortes',
                           'liquidaciones','transacciones_canonicas','matches','errores_conciliacion','sobrantes',
                           'exportaciones_erp','corridas','facturas_comision_sri','parametros_banco_version','cruces_bancarios']
  LOOP
    EXECUTE format('CREATE TRIGGER tg_a_marca BEFORE UPDATE ON %I FOR EACH ROW EXECUTE FUNCTION fn_marca_modificacion()', t);
  END LOOP;
  FOREACH t IN ARRAY ARRAY['partidas_estado_cuenta','partidas_abiertas_erp','calculos']
  LOOP
    EXECUTE format('CREATE TRIGGER tg_a_marca BEFORE UPDATE ON %I FOR EACH ROW EXECUTE FUNCTION fn_marca_actualizacion()', t);
  END LOOP;
END $$;

-- ---------- Estado de cuenta inmutable salvo su estado (R19; PMD-11) ----------
CREATE FUNCTION fn_pec_inmutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF (to_jsonb(NEW) - 'estado_conciliacion' - 'updated_at')
     IS DISTINCT FROM (to_jsonb(OLD) - 'estado_conciliacion' - 'updated_at') THEN
    RAISE EXCEPTION 'partidas_estado_cuenta es inmutable salvo estado_conciliacion (id=%)', OLD.id;
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tg_pec_inmutable BEFORE UPDATE ON partidas_estado_cuenta
  FOR EACH ROW EXECUTE FUNCTION fn_pec_inmutable();

-- ---------- Corridas (PMD-01, PMD-06) ----------
CREATE FUNCTION fn_corrida_inmutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF NEW.carga_reporte_id IS DISTINCT FROM OLD.carga_reporte_id THEN
    RAISE EXCEPTION 'la carga sellada de la corrida % no se cambia', OLD.id;
  END IF;
  IF OLD.estado IN ('CANCELADA','ANULADA') THEN
    RAISE EXCEPTION 'la corrida % está en un estado final', OLD.id;
  END IF;
  IF OLD.estado = 'FALLIDA' AND NEW.estado NOT IN ('FALLIDA','EN_EJECUCION') THEN
    RAISE EXCEPTION 'la corrida % fallida solo puede reanudarse', OLD.id;
  END IF;
  IF OLD.estado = 'COMPLETADA' AND (
       NEW.estado <> 'ANULADA'
       OR (to_jsonb(NEW) - 'estado' - 'updated_at' - 'version_fila')
          IS DISTINCT FROM (to_jsonb(OLD) - 'estado' - 'updated_at' - 'version_fila')) THEN
    RAISE EXCEPTION 'la corrida % completada solo puede anularse', OLD.id;
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tg_corrida_inmutable BEFORE UPDATE ON corridas
  FOR EACH ROW EXECUTE FUNCTION fn_corrida_inmutable();

CREATE FUNCTION fn_corrida_carga_valida() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_tipo TEXT; v_estado TEXT;
BEGIN
  SELECT tipo, estado INTO v_tipo, v_estado FROM archivos_ingestados WHERE id = NEW.carga_reporte_id;
  IF v_tipo IS DISTINCT FROM 'PARTIDAS_ABIERTAS_ERP' OR v_estado IS DISTINCT FROM 'PROCESADO' THEN
    RAISE EXCEPTION 'la carga % no es un reporte de cuentas por cobrar procesado', NEW.carga_reporte_id;
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tg_corrida_carga_valida BEFORE INSERT ON corridas
  FOR EACH ROW EXECUTE FUNCTION fn_corrida_carga_valida();

-- ---------- Parámetros publicados inmutables (D-9; PMD-11) ----------
CREATE FUNCTION fn_pbv_inmutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF OLD.estado = 'RETIRADO' THEN
    RAISE EXCEPTION 'parametros_banco_version % RETIRADO es inmutable', OLD.id;
  END IF;
  IF OLD.estado = 'PUBLICADO' AND (
       NEW.estado <> 'RETIRADO'
       OR (to_jsonb(NEW) - 'estado' - 'retirado_por' - 'retirado_at' - 'updated_at' - 'version_fila')
          IS DISTINCT FROM (to_jsonb(OLD) - 'estado' - 'retirado_por' - 'retirado_at' - 'updated_at' - 'version_fila')) THEN
    RAISE EXCEPTION 'parametros_banco_version % PUBLICADO solo admite pasar a RETIRADO', OLD.id;
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tg_pbv_inmutable BEFORE UPDATE ON parametros_banco_version
  FOR EACH ROW EXECUTE FUNCTION fn_pbv_inmutable();

-- ---------- Corte (PMD-03) ----------
CREATE FUNCTION fn_corte_inmutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF OLD.estado = 'CERRADO' THEN
    RAISE EXCEPTION 'el corte % está cerrado y no se modifica', OLD.id;
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tg_corte_inmutable BEFORE UPDATE ON cortes
  FOR EACH ROW EXECUTE FUNCTION fn_corte_inmutable();

CREATE FUNCTION fn_corte_abierto() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_estado TEXT;
BEGIN
  SELECT estado INTO v_estado FROM cortes WHERE id = NEW.corte_id FOR SHARE;
  IF v_estado = 'CERRADO' THEN
    RAISE EXCEPTION 'el corte % está cerrado: solo consulta', NEW.corte_id;
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tg_err_corte_abierto BEFORE INSERT OR UPDATE ON errores_conciliacion
  FOR EACH ROW EXECUTE FUNCTION fn_corte_abierto();
CREATE TRIGGER tg_corr_corte_abierto BEFORE INSERT ON corridas
  FOR EACH ROW EXECUTE FUNCTION fn_corte_abierto();

-- ---------- Cruces bancarios: la cabecera cuadra con sus líneas (PMD-02) ----------
CREATE FUNCTION fn_cruce_bancario_cuadra() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_id BIGINT; v_liq NUMERIC(14,2); v_mov NUMERIC(14,2);
BEGIN
  IF TG_TABLE_NAME = 'cruces_bancarios' THEN v_id := NEW.id; ELSE v_id := NEW.cruce_bancario_id; END IF;
  SELECT importe_liquidaciones, importe_movimientos INTO v_liq, v_mov FROM cruces_bancarios WHERE id = v_id;
  IF v_liq IS DISTINCT FROM (SELECT COALESCE(sum(importe_aplicado), 0) FROM cruce_bancario_liquidaciones WHERE cruce_bancario_id = v_id)
  OR v_mov IS DISTINCT FROM (SELECT COALESCE(sum(importe_aplicado), 0) FROM cruce_bancario_partidas WHERE cruce_bancario_id = v_id) THEN
    RAISE EXCEPTION 'el cruce bancario % no cuadra con sus líneas', v_id;
  END IF;
  RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER tg_cb_cuadra  AFTER INSERT OR UPDATE ON cruces_bancarios
  DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION fn_cruce_bancario_cuadra();
CREATE CONSTRAINT TRIGGER tg_cbl_cuadra AFTER INSERT OR UPDATE ON cruce_bancario_liquidaciones
  DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION fn_cruce_bancario_cuadra();
CREATE CONSTRAINT TRIGGER tg_cbp_cuadra AFTER INSERT OR UPDATE ON cruce_bancario_partidas
  DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION fn_cruce_bancario_cuadra();

-- ---------- Pack de cada archivo (DEC-058 punto 4) ----------
-- El estado de cuenta compartido y el reporte de BC los lee el pack común; la liquidación y el complemento del
-- portal, el pack de su banco. Las facturas del SRI se deciden en H4 (DEC-058 §3).
CREATE FUNCTION fn_archivo_pack_coherente() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_ambito TEXT; v_banco BIGINT;
BEGIN
  IF NEW.bank_pack_id IS NULL THEN
    RETURN NEW;
  END IF;
  SELECT ambito, banco_id INTO v_ambito, v_banco FROM bank_packs WHERE id = NEW.bank_pack_id;
  IF NEW.tipo IN ('ESTADO_CUENTA','PARTIDAS_ABIERTAS_ERP') AND v_ambito IS DISTINCT FROM 'COMUN' THEN
    RAISE EXCEPTION 'el archivo % (%) debe usar el pack común', NEW.id, NEW.tipo;
  END IF;
  IF NEW.tipo IN ('LIQUIDACION','PORTAL_COMPLEMENTO')
     AND (v_ambito IS DISTINCT FROM 'LIQUIDADOR' OR v_banco IS DISTINCT FROM NEW.banco_id) THEN
    RAISE EXCEPTION 'el archivo % (%) debe usar el pack de su banco', NEW.id, NEW.tipo;
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tg_archivo_pack BEFORE INSERT OR UPDATE OF bank_pack_id, tipo, banco_id ON archivos_ingestados
  FOR EACH ROW EXECUTE FUNCTION fn_archivo_pack_coherente();

-- ---------- Enriquecimiento de Diners (DEC-058 punto 3) ----------
CREATE FUNCTION fn_tc_complemento_portal() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_tipo TEXT;
BEGIN
  IF NEW.archivo_complemento_id IS NOT NULL THEN
    SELECT tipo INTO v_tipo FROM archivos_ingestados WHERE id = NEW.archivo_complemento_id;
    IF v_tipo IS DISTINCT FROM 'PORTAL_COMPLEMENTO' THEN
      RAISE EXCEPTION 'el archivo % no es un complemento del portal', NEW.archivo_complemento_id;
    END IF;
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER tg_tc_complemento BEFORE INSERT OR UPDATE OF archivo_complemento_id ON transacciones_canonicas
  FOR EACH ROW EXECUTE FUNCTION fn_tc_complemento_portal();

-- ---------- Columnas de origen inmutables (DEC-058 punto 5; PMD-13) ----------
-- Los argumentos son las columnas que no cambian nunca. Con «+» delante, la columna puede pasar una sola vez de
-- vacía a un valor (se rellena al terminar de leer el archivo o al corregir con el valor original guardado).
CREATE FUNCTION fn_origen_inmutable() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
  v_arg     TEXT;
  v_col     TEXT;
  v_una_vez BOOLEAN;
  v_antes   JSONB := to_jsonb(OLD);
  v_despues JSONB := to_jsonb(NEW);
BEGIN
  FOREACH v_arg IN ARRAY TG_ARGV LOOP
    v_una_vez := left(v_arg, 1) = '+';
    v_col := CASE WHEN v_una_vez THEN substr(v_arg, 2) ELSE v_arg END;
    IF NOT v_antes ? v_col THEN
      RAISE EXCEPTION 'fn_origen_inmutable: la columna %.% no existe', TG_TABLE_NAME, v_col;
    END IF;
    IF (v_antes -> v_col) IS DISTINCT FROM (v_despues -> v_col)
       AND NOT (v_una_vez AND v_antes -> v_col = 'null'::jsonb) THEN
      RAISE EXCEPTION 'la columna de origen %.% no se modifica (id=%)', TG_TABLE_NAME, v_col, OLD.id;
    END IF;
  END LOOP;
  RETURN NEW;
END $$;
CREATE TRIGGER tg_tc_origen BEFORE UPDATE ON transacciones_canonicas
  FOR EACH ROW EXECUTE FUNCTION fn_origen_inmutable('archivo_id','nro_linea','hash_linea','raw','+valores_originales');
CREATE TRIGGER tg_pax_origen BEFORE UPDATE ON partidas_abiertas_erp
  FOR EACH ROW EXECUTE FUNCTION fn_origen_inmutable('archivo_id','nro_linea','raw','identidad_hash','identidad_regla',
                                                    '+valores_originales');
CREATE TRIGGER tg_liq_origen BEFORE UPDATE ON liquidaciones
  FOR EACH ROW EXECUTE FUNCTION fn_origen_inmutable('archivo_id','numero_liquidacion','+codigo_establecimiento','+marca',
                                                    '+fecha_corte','+fecha_pago_teorica','+total_bruto','+total_comision',
                                                    '+total_iva','+total_renta','+total_neto');
CREATE TRIGGER tg_sri_origen BEFORE UPDATE ON facturas_comision_sri
  FOR EACH ROW EXECUTE FUNCTION fn_origen_inmutable('numero_autorizacion_sri','+fecha_emision','+base','+iva','+total');

-- ---------- Particiones bajo demanda (PMD-09) ----------
CREATE FUNCTION fn_asegurar_particion_mensual(p_tabla TEXT, p_fecha DATE) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path = conciliacion, pg_temp AS $$
DECLARE
  v_desde  DATE := date_trunc('month', p_fecha)::date;
  v_hasta  DATE := (date_trunc('month', p_fecha) + interval '1 month')::date;
  v_nombre TEXT := p_tabla || '_' || to_char(p_fecha, 'YYYYMM');
BEGIN
  IF p_tabla NOT IN ('transacciones_canonicas','partidas_estado_cuenta') THEN
    RAISE EXCEPTION 'tabla no particionada por mes: %', p_tabla;
  END IF;
  EXECUTE format('CREATE TABLE IF NOT EXISTS conciliacion.%I PARTITION OF conciliacion.%I FOR VALUES FROM (%L) TO (%L)',
                 v_nombre, p_tabla, v_desde, v_hasta);
END $$;
REVOKE ALL ON FUNCTION fn_asegurar_particion_mensual(TEXT, DATE) FROM PUBLIC;
