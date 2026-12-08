-- V007__corrida_de_preparacion.sql — la corrida de preparación, la etapa 1 del proceso en tres etapas: normaliza,
-- separa los rechazados y calcula sin el reporte del ERP (AP-293, 07-dic-2026; D-P1 a).
--
-- Impacto: solo la tabla corridas y la vista v_historico_corridas. Un tipo más de corrida, PREPARACION, y
-- carga_reporte_id opcional solo para ese tipo. No toca datos: las corridas que ya existen cumplen las restricciones
-- nuevas. La función del trigger que comprueba la carga no la exige cuando no la hay. La vista llama «Preparación» a la
-- corrida de preparación, con las mismas columnas, en el mismo orden y con los mismos tipos.
-- Compatibilidad: hacia atrás. CREATE OR REPLACE conserva los permisos de la función y de la vista.
--
-- Reversión (la ejecuta solo el líder técnico, y solo si no hay corridas PREPARACION; no borra datos):
--   ALTER TABLE corridas DROP CONSTRAINT ck_corr_carga;
--   ALTER TABLE corridas ALTER COLUMN carga_reporte_id SET NOT NULL;
--   ALTER TABLE corridas DROP CONSTRAINT corridas_tipo_check;
--   ALTER TABLE corridas ADD CONSTRAINT corridas_tipo_check CHECK (tipo IN ('CONCILIACION','REPROCESO_ERRORES'));
--   -- recrear fn_corrida_carga_valida con la definición de V002 y v_historico_corridas con la de V006
--   DELETE FROM flyway_schema_history WHERE version = '7';
-- Una migración aplicada nunca se edita: se corrige con otra.

ALTER TABLE corridas DROP CONSTRAINT corridas_tipo_check;
ALTER TABLE corridas ADD CONSTRAINT corridas_tipo_check
  CHECK (tipo IN ('PREPARACION','CONCILIACION','REPROCESO_ERRORES'));

ALTER TABLE corridas ALTER COLUMN carga_reporte_id DROP NOT NULL;
ALTER TABLE corridas ADD CONSTRAINT ck_corr_carga
  CHECK (tipo = 'PREPARACION' OR carga_reporte_id IS NOT NULL);

CREATE OR REPLACE FUNCTION fn_corrida_carga_valida() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_tipo TEXT; v_estado TEXT;
BEGIN
  -- La preparación no lleva reporte del ERP (ck_corr_carga)
  IF NEW.carga_reporte_id IS NULL THEN
    RETURN NEW;
  END IF;
  SELECT tipo, estado INTO v_tipo, v_estado FROM archivos_ingestados WHERE id = NEW.carga_reporte_id;
  IF v_tipo IS DISTINCT FROM 'PARTIDAS_ABIERTAS_ERP' OR v_estado IS DISTINCT FROM 'PROCESADO' THEN
    RAISE EXCEPTION 'la carga % no es un reporte de cuentas por cobrar procesado', NEW.carga_reporte_id;
  END IF;
  RETURN NEW;
END $$;

CREATE OR REPLACE VIEW v_historico_corridas AS
  SELECT 'CORRIDA'::text AS tipo_evento, c.id AS registro_id, c.banco_id, c.estado,
         c.iniciada_at AS ocurrido_at,
         CASE c.tipo WHEN 'REPROCESO_ERRORES' THEN 'Reproceso de errores del corte '
                     WHEN 'PREPARACION' THEN 'Preparación del corte '
                     ELSE 'Conciliación del corte ' END
           || co.fecha_desde::text || ' a ' || co.fecha_hasta::text AS detalle,
         c.corte_id
    FROM corridas c JOIN cortes co ON co.id = c.corte_id
  UNION ALL
  SELECT 'ARCHIVO', a.id, a.banco_id, a.estado, a.recibido_at, a.tipo || ': ' || a.nombre_original,
         CASE WHEN a.metadatos->>'corte_id' ~ '^[0-9]{1,18}$' THEN (a.metadatos->>'corte_id')::bigint END
    FROM archivos_ingestados a
  UNION ALL
  SELECT 'DESCARGA_RPA', d.id, d.banco_id, d.estado, d.iniciada_at,
         coalesce(d.motivo_fallo, 'Descarga automática'), NULL::bigint
    FROM descargas_rpa d
  UNION ALL
  SELECT 'EXPORTACION', e.id, e.banco_id, e.estado, e.created_at,
         'Archivo ' || e.plantilla || ' con fecha contable ' || e.fecha_contable::text || ': ' || e.total_lineas::text
           || ' líneas por ' || e.total_valor::text,
         e.corte_id
    FROM exportaciones_erp e
  UNION ALL
  SELECT 'EXPORTABLE', x.id, x.banco_id, 'GENERADO', x.created_at,
         CASE x.tipo WHEN 'CONCILIADO_PERIODO' THEN 'Excel de lo conciliado' ELSE 'Excel de errores y no cruzados' END
           || coalesce(' del periodo ' || x.periodo, '') || ': ' || x.total_filas::text || ' filas',
         xc.corte_id
    FROM exportables_excel x LEFT JOIN corridas xc ON xc.id = x.corrida_id;
