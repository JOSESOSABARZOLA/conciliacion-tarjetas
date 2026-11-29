#!/usr/bin/env bash
# Crea los roles y el esquema de la base local (DEC-013 §2.2), como lo haría quien administra la base de datos. Las
# tablas no: las crea Flyway al arrancar la aplicación, con el rol dueño.
# Lo ejecuta la imagen oficial de PostgreSQL una sola vez, cuando el volumen de datos está vacío (compose.local.yaml).
# Las claves llegan del .env y son desechables (ENV-04). Ejecutarlo otra vez deja el mismo estado (SH-02).
set -euo pipefail

if [[ "${1:-}" == "--help" ]]; then
  cat <<'AYUDA'
Uso: lo ejecuta el contenedor postgres de docker/compose.local.yaml al crear la base local.
Necesita POSTGRES_DB (y POSTGRES_USER, por omisión postgres), CONCILIACION_OWNER_CLAVE y CONCILIACION_APP_CLAVE, que el compose toma del .env.
Crea conciliacion_owner, conciliacion_app y conciliacion_lectura (este último sin clave: no puede entrar) y el
esquema conciliacion del dueño. No crea tablas ni borra nada.
AYUDA
  exit 0
fi

# POSTGRES_USER solo lo define el entrypoint de la imagen; fuera de él vale lo mismo que su valor por omisión.
psql -v ON_ERROR_STOP=1 --username "${POSTGRES_USER:-postgres}" --dbname "$POSTGRES_DB" \
  -v clave_owner="$CONCILIACION_OWNER_CLAVE" \
  -v clave_app="$CONCILIACION_APP_CLAVE" <<'SQL'
SELECT format('CREATE ROLE conciliacion_owner LOGIN PASSWORD %L', :'clave_owner')
  WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'conciliacion_owner') \gexec
SELECT format('CREATE ROLE conciliacion_app LOGIN PASSWORD %L', :'clave_app')
  WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'conciliacion_app') \gexec
-- Sin clave en local: el rol existe para los permisos de V004 y V005, pero no puede entrar.
SELECT 'CREATE ROLE conciliacion_lectura LOGIN'
  WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'conciliacion_lectura') \gexec
REVOKE ALL ON DATABASE conciliacion FROM PUBLIC;
GRANT CONNECT, TEMPORARY ON DATABASE conciliacion TO conciliacion_owner, conciliacion_app, conciliacion_lectura;
CREATE SCHEMA IF NOT EXISTS conciliacion AUTHORIZATION conciliacion_owner;
SQL
