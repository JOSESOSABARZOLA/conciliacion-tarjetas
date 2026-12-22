-- V012__cuentas_propias.sql — cuentas propias provisionales para preproducción (DEC-075, DEC-076; AP-514 a AP-516).
--
-- Fuera del perfil local, cada persona entra con su correo y una contraseña del sistema. Se guarda solo su huella
-- Argon2id con el prefijo del algoritmo ({argon2}…), nunca la contraseña. Los intentos fallidos bloquean la cuenta
-- durante CONCILIACION_ACCESO_BLOQUEO_MINUTOS; una contraseña temporal del administrador la desbloquea antes y obliga
-- a cambiarla en el siguiente ingreso. Se reemplazan por la identidad de VERIS cuando TI responda Q-21 (DEC-020).
--
-- El rol de lectura deja de ver la huella: pasa de leer toda la tabla a leer sus columnas una a una (DEC-013 §2.3).
--
-- Impacto: columnas nuevas con valores por omisión; los usuarios existentes quedan sin contraseña y no pueden entrar
-- fuera de local hasta que el administrador les dé una temporal. Reversión: DROP de las cuatro columnas y
-- GRANT SELECT ON usuarios TO conciliacion_lectura.

ALTER TABLE usuarios
  ADD COLUMN clave_hash        TEXT,
  ADD COLUMN cambiar_clave     BOOLEAN NOT NULL DEFAULT false,
  ADD COLUMN intentos_fallidos INTEGER NOT NULL DEFAULT 0 CHECK (intentos_fallidos >= 0),
  ADD COLUMN bloqueado_hasta   TIMESTAMPTZ;

COMMENT ON COLUMN usuarios.clave_hash IS 'Huella de la contraseña con el prefijo de su algoritmo; nunca la contraseña (DEC-076)';
COMMENT ON COLUMN usuarios.cambiar_clave IS 'Debe cambiar la contraseña en el siguiente ingreso (DEC-075)';
COMMENT ON COLUMN usuarios.intentos_fallidos IS 'Intentos fallidos seguidos desde el último acceso correcto';
COMMENT ON COLUMN usuarios.bloqueado_hasta IS 'Hasta cuándo dura el bloqueo por intentos fallidos (AP-516)';

REVOKE SELECT ON usuarios FROM conciliacion_lectura;
GRANT SELECT (id, email, nombre, rol, activo, version_fila, created_at, updated_at, cambiar_clave, intentos_fallidos,
  bloqueado_hasta) ON usuarios TO conciliacion_lectura;
