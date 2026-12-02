-- V006__vistas_de_consulta.sql — las vistas de la consulta: el histórico (SCR-016) y la auditoría con su liquidador
-- (SCR-017). Aprobada en AP-231 (01-dic-2026): solo vistas, sin tablas ni datos.
--
-- Impacto: v_historico_corridas no la usaba ningún código. Se rehace con las mismas columnas, en el mismo orden y con los
-- mismos tipos, y añade corte_id al final. Ahora incluye las exportaciones al ERP, llama EXPORTABLE al exportable, como el
-- contrato, y su detalle ya no muestra la ruta interna del almacén. v_auditoria es nueva. Ninguna tabla cambia.
-- Compatibilidad: CREATE OR REPLACE VIEW conserva los permisos de la vista y solo admite columnas añadidas al final.
--
-- Reversión (la ejecuta solo el líder técnico; no borra datos):
--   DROP VIEW v_auditoria;
--   DROP VIEW v_historico_corridas;
--   -- recrear v_historico_corridas con la definición de V001 y volver a dar
--   GRANT SELECT ON v_historico_corridas TO conciliacion_app, conciliacion_lectura;
--   DELETE FROM flyway_schema_history WHERE version = '6';
-- Una migración aplicada nunca se edita: se corrige con otra.

CREATE OR REPLACE VIEW v_historico_corridas AS
  SELECT 'CORRIDA'::text AS tipo_evento, c.id AS registro_id, c.banco_id, c.estado,
         c.iniciada_at AS ocurrido_at,
         CASE c.tipo WHEN 'REPROCESO_ERRORES' THEN 'Reproceso de errores del corte ' ELSE 'Conciliación del corte ' END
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

-- La auditoría con el liquidador de la fila auditada, si tiene: directo, o por su corte o su vale.
CREATE VIEW v_auditoria AS
  SELECT a.id, a.usuario_id, a.accion, a.tabla, a.registro_id, a.antes, a.despues, a.contexto, a.created_at,
         CASE a.tabla
           WHEN 'archivos_ingestados' THEN (SELECT r.banco_id FROM archivos_ingestados r WHERE r.id = a.registro_id)
           WHEN 'bank_packs' THEN (SELECT r.banco_id FROM bank_packs r WHERE r.id = a.registro_id)
           WHEN 'cortes' THEN (SELECT r.banco_id FROM cortes r WHERE r.id = a.registro_id)
           WHEN 'corridas' THEN (SELECT r.banco_id FROM corridas r WHERE r.id = a.registro_id)
           WHEN 'cruces_bancarios' THEN (SELECT r.banco_id FROM cruces_bancarios r WHERE r.id = a.registro_id)
           WHEN 'descargas_rpa' THEN (SELECT r.banco_id FROM descargas_rpa r WHERE r.id = a.registro_id)
           WHEN 'errores_conciliacion' THEN (SELECT co.banco_id FROM errores_conciliacion r
                                               JOIN cortes co ON co.id = r.corte_id WHERE r.id = a.registro_id)
           WHEN 'exportables_excel' THEN (SELECT r.banco_id FROM exportables_excel r WHERE r.id = a.registro_id)
           WHEN 'exportaciones_erp' THEN (SELECT r.banco_id FROM exportaciones_erp r WHERE r.id = a.registro_id)
           WHEN 'liquidaciones' THEN (SELECT r.banco_id FROM liquidaciones r WHERE r.id = a.registro_id)
           WHEN 'sobrantes' THEN (SELECT t.banco_id FROM sobrantes r
                                    JOIN transacciones_canonicas t ON t.id = r.transaccion_id
                                   WHERE r.id = a.registro_id LIMIT 1)
         END AS banco_id
    FROM auditoria a;

GRANT SELECT ON v_auditoria TO conciliacion_app, conciliacion_lectura;
GRANT SELECT ON v_historico_corridas TO conciliacion_lectura;
