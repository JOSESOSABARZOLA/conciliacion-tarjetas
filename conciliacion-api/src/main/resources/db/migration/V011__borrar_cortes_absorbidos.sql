-- V011__borrar_cortes_absorbidos.sql — la aplicación puede borrar un corte absorbido por otro (AP-369; DEC-069).
--
-- Las liquidaciones subidas juntas van a un solo corte, que se amplía de la primera a la última de sus semanas. Si al
-- ampliarse se cruza con otro corte abierto y sin corridas, lo absorbe: sus archivos pasan al corte ampliado y el otro
-- tiene que desaparecer, porque dos cortes del mismo banco no se cruzan.
--
-- Excepción a DEC-013 §2.3 (V004: la aplicación lee, inserta y actualiza, nunca borra), aprobada por el líder técnico en
-- AP-369 y anotada en DEC-069. Solo para cortes: el resto sigue sin DELETE. La aplicación solo borra un corte abierto y
-- sin corridas (CorteRepository.borrarAbsorbido); nada más apunta a un corte así, y las claves foráneas de
-- liquidaciones, vales, errores, cruces, exportaciones y corridas impedirían borrar uno que tuviera algo.
--
-- Impacto: no toca datos ni estructura; solo un privilegio.
--
-- Reversión (la ejecuta solo el líder técnico). Exige volver también el código a la versión anterior a AP-369, que ya no
-- podría absorber cortes:
--   REVOKE DELETE ON cortes FROM conciliacion_app;
--   DELETE FROM flyway_schema_history WHERE version = '11';

GRANT DELETE ON cortes TO conciliacion_app;
