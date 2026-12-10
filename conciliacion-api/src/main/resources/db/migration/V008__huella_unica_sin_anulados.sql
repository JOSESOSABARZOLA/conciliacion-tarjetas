-- V008__huella_unica_sin_anulados.sql — un archivo idéntico a uno anulado se puede volver a subir (AP-321, 09-dic-2026).
--
-- Impacto: solo el índice ux_archivos_hash de archivos_ingestados. Deja de contar los archivos anulados: la huella sigue
-- siendo única entre los demás, así que un archivo idéntico a uno vivo sigue sin procesarse dos veces (RID-10, RB-30).
-- No toca datos y no cambia el nombre del índice. Las huellas que ya existen cumplen el índice nuevo, que es más laxo.
-- Compatibilidad: hacia atrás. La consulta del archivo por su huella filtra los anulados y así usa el índice parcial.
--
-- Reversión (la ejecuta solo el líder técnico; no borra datos):
--   -- Antes: con un archivo anulado y otro idéntico recibido después, el índice completo no se puede crear. El líder
--   -- técnico decide qué hacer con esas filas; esta consulta las lista:
--   --   SELECT hash_sha256, array_agg(id ORDER BY id) FROM archivos_ingestados GROUP BY 1 HAVING count(*) > 1;
--   DROP INDEX ux_archivos_hash;
--   CREATE UNIQUE INDEX ux_archivos_hash ON archivos_ingestados (hash_sha256);
--   DELETE FROM flyway_schema_history WHERE version = '8';
-- Una migración aplicada nunca se edita: se corrige con otra.

DROP INDEX ux_archivos_hash;
CREATE UNIQUE INDEX ux_archivos_hash ON archivos_ingestados (hash_sha256) WHERE estado <> 'ANULADO';
