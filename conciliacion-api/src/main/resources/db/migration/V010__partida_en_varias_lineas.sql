-- V010__partida_en_varias_lineas.sql — un vale conciliado con las varias líneas en que AX registró su cobro (AP-364;
-- EXC-03, V4 §4.6; DEC-067).
--
-- Hasta ahora un vale tenía como mucho un cruce vivo (ux_match_tx_vivo). Cuando la analista concilia una partida en
-- varias líneas, el vale queda con un cruce MANUAL por cada línea, todos marcados con varias_lineas.
--
-- Impacto: no toca datos. Añade una columna con valor por defecto (sin reescribir la tabla en PostgreSQL 18), una
-- restricción y rehace un índice único con una condición más.
--   - matches.varias_lineas: el cruce es una de las líneas de una partida en varias líneas. Solo un cruce MANUAL puede
--     serlo (ck_match_varias_lineas): lo crea una persona, nunca el motor.
--   - ux_match_tx_vivo: sigue habiendo un solo cruce vivo por vale, salvo los de las varias líneas.
--   - ux_match_cxc_vivo no cambia: una cuenta por cobrar nunca se cruza con dos vales (RB-33).
-- Que un vale no mezcle un cruce normal vivo con cruces de varias líneas lo asegura la aplicación: concilia solo el
-- vale que está NO_CUADRADA y lo pasa a CONCILIADA en la misma transacción, y el motor no inserta un cruce para un vale
-- que ya tiene uno vivo (NOT EXISTS en MatchRepository). El INSERT del motor nombra la condición nueva del índice en
-- su ON CONFLICT: la base y el código van juntos.
-- Privilegios: la columna hereda los de la tabla (V004); no hace falta ningún GRANT.
--
-- Transaccional y sin CONCURRENTLY: una sola instancia que migra al arrancar, antes de atender peticiones.
--
-- Reversión (la ejecuta solo el líder técnico, con respaldo previo; borra la marca de las líneas). Exige volver también
-- el código a la versión anterior a AP-364, porque su ON CONFLICT ya no coincidiría con el índice:
--   Antes, ningún vale puede tener dos cruces vivos: deshacerlos o confirmar que no hay ninguno con
--     SELECT transaccion_id FROM matches WHERE estado IN ('PROPUESTO','CONFIRMADO')
--     GROUP BY transaccion_id HAVING count(*) > 1;
--   DROP INDEX IF EXISTS ux_match_tx_vivo;
--   CREATE UNIQUE INDEX ux_match_tx_vivo ON matches (transaccion_id) WHERE estado IN ('PROPUESTO','CONFIRMADO');
--   ALTER TABLE matches DROP CONSTRAINT IF EXISTS ck_match_varias_lineas;
--   ALTER TABLE matches DROP COLUMN IF EXISTS varias_lineas;
--   DELETE FROM flyway_schema_history WHERE version = '10';
-- Una migración aplicada nunca se edita: se corrige con otra, con su aprobación.

ALTER TABLE matches ADD COLUMN varias_lineas BOOLEAN NOT NULL DEFAULT false;

ALTER TABLE matches ADD CONSTRAINT ck_match_varias_lineas CHECK (NOT varias_lineas OR tipo = 'MANUAL');

DROP INDEX ux_match_tx_vivo;
CREATE UNIQUE INDEX ux_match_tx_vivo ON matches (transaccion_id)
  WHERE estado IN ('PROPUESTO','CONFIRMADO') AND NOT varias_lineas;
