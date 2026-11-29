-- V001__modelo_nucleo.sql — tablas, restricciones, índices y vista del modelo de conciliación.
-- Fuente: línea base DEC-012 con DEC-013 y DEC-058; validada en PostgreSQL 18.7 con 146 pruebas (TSK-022).
-- Esquema: el que fija Flyway (spring.flyway.default-schema = conciliacion); los roles los crea quien administra
-- la base de datos (DEC-013 §2.2).
-- Reversión (DEC-013 §7): eliminar el esquema conciliacion y crearlo de nuevo vacío. Es destructivo: N3, lo
-- ejecuta solo el líder técnico, con respaldo previo. Una migración aplicada nunca se edita: se corrige con otra.
-- ============ Catálogos ============
CREATE TABLE usuarios (
  id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  email         TEXT NOT NULL UNIQUE,
  nombre        TEXT NOT NULL,
  rol           TEXT NOT NULL CHECK (rol IN ('ANALISTA','CONTADORA','AUDITOR','ADMIN','SISTEMA')),   -- PMD-05
  activo        BOOLEAN NOT NULL DEFAULT true,
  version_fila  INTEGER NOT NULL DEFAULT 0,                                                       -- PMD-07
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),                                               -- PMD-11
  updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()                                                -- PMD-11
);

CREATE TABLE marcas (                                                                             -- PMD-05
  codigo      TEXT PRIMARY KEY,
  nombre      TEXT NOT NULL,
  tipo        TEXT NOT NULL CHECK (tipo IN ('MARCA','RED')),
  activo      BOOLEAN NOT NULL DEFAULT true,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE motivos_error (                                                                      -- PMD-05
  codigo       TEXT PRIMARY KEY,
  nombre       TEXT NOT NULL,
  grupo_v4     TEXT NOT NULL CHECK (grupo_v4 IN ('SIN_COINCIDENCIA','DIFERENCIA_VALOR','RECHAZO','SOBRANTE')),
  descripcion  TEXT,
  activo       BOOLEAN NOT NULL DEFAULT true,
  created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE acciones_auditoria (                                                                 -- PMD-05
  codigo         TEXT PRIMARY KEY,
  descripcion    TEXT NOT NULL,
  evento_minimo  BOOLEAN NOT NULL DEFAULT false,
  activo         BOOLEAN NOT NULL DEFAULT true,
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE bancos (
  id                         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  codigo                     TEXT NOT NULL UNIQUE,
  nombre                     TEXT NOT NULL,
  ruc                        TEXT,
  es_adquirente              BOOLEAN NOT NULL DEFAULT false,
  es_receptor                BOOLEAN NOT NULL DEFAULT false,
  marcas                     TEXT[],
  registra_factura_comision  BOOLEAN NOT NULL DEFAULT false,
  activo                     BOOLEAN NOT NULL DEFAULT true,
  version_fila               INTEGER NOT NULL DEFAULT 0,                                          -- PMD-07
  created_at                 TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at                 TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE cuentas_bancarias (
  id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  banco_id       BIGINT NOT NULL REFERENCES bancos(id),
  numero_cuenta  TEXT NOT NULL,
  descripcion    TEXT,
  es_principal   BOOLEAN NOT NULL DEFAULT true,
  activo         BOOLEAN NOT NULL DEFAULT true,
  version_fila   INTEGER NOT NULL DEFAULT 0,                                                      -- PMD-07
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),                                              -- PMD-11
  updated_at     TIMESTAMPTZ NOT NULL DEFAULT now(),                                              -- PMD-11
  UNIQUE (banco_id, numero_cuenta)
);

CREATE TABLE bank_packs (
  id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  ambito          TEXT NOT NULL DEFAULT 'LIQUIDADOR' CHECK (ambito IN ('LIQUIDADOR','COMUN')),           -- DEC-058 p. 4
  banco_id        BIGINT REFERENCES bancos(id),                                                    -- vacío solo en el pack común
  pack_version    TEXT NOT NULL,
  git_commit      TEXT NOT NULL,
  pack_hash       TEXT NOT NULL CHECK (pack_hash ~ '^[0-9a-f]{64}$'),                             -- PMD-10
  schema_version  INTEGER NOT NULL,
  config          JSONB NOT NULL,
  desplegado_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ck_bp_ambito CHECK ((ambito = 'COMUN') = (banco_id IS NULL)),                          -- DEC-058 p. 4
  CONSTRAINT ux_bp_version UNIQUE NULLS NOT DISTINCT (banco_id, pack_version),                      -- también el común
  UNIQUE (pack_hash)
);

-- ============ Ingesta ============
CREATE TABLE descargas_rpa (                       -- antes de archivos_ingestados: ya no hace falta ALTER
  id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  banco_id       BIGINT NOT NULL REFERENCES bancos(id),
  portal         TEXT NOT NULL,
  rango_desde    DATE,
  rango_hasta    DATE,
  estado         TEXT NOT NULL CHECK (estado IN ('EN_CURSO','OK','FALLIDA','SIN_DATOS')),
  motivo_fallo   TEXT,
  intentos       INTEGER NOT NULL DEFAULT 1,
  iniciada_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  finalizada_at  TIMESTAMPTZ,
  created_by     BIGINT NOT NULL REFERENCES usuarios(id),                                         -- PMD-11
  version_fila   INTEGER NOT NULL DEFAULT 0,
  updated_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_rpa_banco_fecha ON descargas_rpa (banco_id, iniciada_at);
CREATE INDEX ix_rpa_fallidas ON descargas_rpa (iniciada_at) WHERE estado = 'FALLIDA';

CREATE TABLE archivos_ingestados (
  id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  banco_id          BIGINT REFERENCES bancos(id),
  bank_pack_id      BIGINT REFERENCES bank_packs(id),
  tipo              TEXT NOT NULL CHECK (tipo IN ('LIQUIDACION','PORTAL_COMPLEMENTO','ESTADO_CUENTA','PARTIDAS_ABIERTAS_ERP','FACTURAS_SRI')),
  origen            TEXT NOT NULL CHECK (origen IN ('SFTP','PORTAL','CORREO','CARPETA_RED','CARGA_MANUAL','RPA')),
  descarga_rpa_id   BIGINT REFERENCES descargas_rpa(id),
  nombre_original   TEXT NOT NULL,
  ruta_almacen      TEXT NOT NULL,
  hash_sha256       TEXT NOT NULL CHECK (hash_sha256 ~ '^[0-9a-f]{64}$'),                         -- PMD-10
  tamano_bytes      BIGINT NOT NULL,
  archivo_padre_id  BIGINT REFERENCES archivos_ingestados(id),
  estado            TEXT NOT NULL DEFAULT 'RECIBIDO'                                              -- PMD-06
                    CHECK (estado IN ('RECIBIDO','VALIDADO','RECHAZADO','PROCESANDO','PROCESADO','ERROR_PROCESO','ANULADO')),
  error_detalle     TEXT,
  total_registros   INTEGER,
  total_monto       NUMERIC(14,2),
  metadatos         JSONB,
  recibido_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  procesado_at      TIMESTAMPTZ,
  created_by        BIGINT NOT NULL REFERENCES usuarios(id),                                      -- PMD-11
  version_fila      INTEGER NOT NULL DEFAULT 0,
  updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ck_arch_pack CHECK (estado NOT IN ('VALIDADO','PROCESANDO','PROCESADO','ERROR_PROCESO')   -- DEC-058 p. 4
                                 OR bank_pack_id IS NOT NULL)
);
CREATE UNIQUE INDEX ux_archivos_hash ON archivos_ingestados (hash_sha256);
CREATE INDEX ix_archivos_banco_tipo ON archivos_ingestados (banco_id, tipo, recibido_at);
CREATE INDEX ix_archivos_cola ON archivos_ingestados (estado) WHERE estado IN ('RECIBIDO','VALIDADO');

-- ============ Corte (PMD-03) ============
CREATE TABLE cortes (
  id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  banco_id      BIGINT NOT NULL REFERENCES bancos(id),
  fecha_desde   DATE   NOT NULL,
  fecha_hasta   DATE   NOT NULL,
  estado        TEXT   NOT NULL DEFAULT 'ABIERTO' CHECK (estado IN ('ABIERTO','CONCILIADO_BANCO','CERRADO')),
  aprobado_por  BIGINT REFERENCES usuarios(id),
  aprobado_at   TIMESTAMPTZ,
  version_fila  INTEGER NOT NULL DEFAULT 0,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ux_corte_inicio UNIQUE (banco_id, fecha_desde),
  CONSTRAINT ck_corte_rango   CHECK (fecha_hasta >= fecha_desde),
  CONSTRAINT ck_corte_cerrado CHECK (estado <> 'CERRADO' OR (aprobado_por IS NOT NULL AND aprobado_at IS NOT NULL))
);

CREATE TABLE liquidaciones (
  id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  banco_id                BIGINT NOT NULL REFERENCES bancos(id),
  archivo_id              BIGINT NOT NULL REFERENCES archivos_ingestados(id),                     -- PMD-04 a
  corte_id                BIGINT NOT NULL REFERENCES cortes(id),                                  -- PMD-03
  numero_liquidacion      TEXT,
  numero_liquidacion_5d   TEXT GENERATED ALWAYS AS (right(numero_liquidacion, 5)) STORED,
  codigo_establecimiento  TEXT,
  marca                   TEXT REFERENCES marcas(codigo),                                         -- PMD-05
  fecha_corte             DATE,
  fecha_pago_teorica      DATE,
  fecha_pago_real         DATE,
  total_bruto             NUMERIC(14,2),
  total_comision          NUMERIC(14,2),
  total_iva               NUMERIC(14,2),
  total_renta             NUMERIC(14,2),
  total_neto              NUMERIC(14,2),
  estado                  TEXT NOT NULL CHECK (estado IN ('ABIERTA','CONCILIADA_BANCO','CERRADA','ANULADA')),   -- PMD-06
  version_fila            INTEGER NOT NULL DEFAULT 0,
  created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at              TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_liq_numero ON liquidaciones (banco_id, numero_liquidacion, marca) NULLS NOT DISTINCT   -- PMD-04 a
  WHERE numero_liquidacion IS NOT NULL AND estado <> 'ANULADA';
CREATE INDEX ix_liq_5d ON liquidaciones (numero_liquidacion_5d);
CREATE INDEX ix_liq_banco_corte ON liquidaciones (banco_id, fecha_corte);
CREATE INDEX ix_liq_corte ON liquidaciones (corte_id);

-- ============ Detalle (particionado) ============
CREATE TABLE transacciones_canonicas (
  id                      BIGINT GENERATED ALWAYS AS IDENTITY,
  archivo_id              BIGINT NOT NULL REFERENCES archivos_ingestados(id),
  banco_id                BIGINT NOT NULL REFERENCES bancos(id),
  liquidacion_id          BIGINT REFERENCES liquidaciones(id),
  corte_id                BIGINT NOT NULL REFERENCES cortes(id),                                  -- PMD-03
  bank_pack_id            BIGINT NOT NULL REFERENCES bank_packs(id),
  nro_linea               INTEGER NOT NULL CHECK (nro_linea > 0),                                 -- PMD-10 d
  lote                    TEXT,
  referencia              TEXT,
  autorizacion            TEXT,
  voucher                 TEXT,
  numero_liquidacion      TEXT,
  fecha_transaccion       DATE NOT NULL,
  fecha_proceso           DATE,
  valor_bruto             NUMERIC(14,2) NOT NULL,
  valor_neto              NUMERIC(14,2),
  codigo_establecimiento  TEXT,
  codigo_comercio         TEXT,
  sede                    TEXT,
  marca                   TEXT REFERENCES marcas(codigo),                                         -- PMD-05
  marca_reclasificada     TEXT REFERENCES marcas(codigo),                                         -- PMD-05
  estado                  TEXT NOT NULL CHECK (estado IN ('NORMALIZADA','PROPUESTA_DEBIL','NO_CUADRADA','PENDIENTE_LEGITIMA',
                                                          'CONCILIADA','SOBRANTE','EXPORTADA','CONTABILIZADA','RECHAZADA','ANULADA')),
  es_rechazo              BOOLEAN NOT NULL DEFAULT false,
  causal_rechazo          TEXT,
  archivo_complemento_id  BIGINT REFERENCES archivos_ingestados(id),                              -- DEC-058 p. 3
  complemento             TEXT NOT NULL DEFAULT 'NO_APLICA'                                       -- DEC-058 p. 3
                          CHECK (complemento IN ('NO_APLICA','ENRIQUECIDA','SIN_PAR')),
  hash_linea              TEXT NOT NULL,
  raw                     JSONB NOT NULL,
  valores_originales      JSONB,
  banco_reclasificado_id  BIGINT REFERENCES bancos(id),
  version_fila            INTEGER NOT NULL DEFAULT 0,                                             -- PMD-07
  created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (id, fecha_transaccion),
  CONSTRAINT ux_tc_linea UNIQUE (archivo_id, nro_linea, fecha_transaccion),                        -- PMD-10 d
  CONSTRAINT ck_tc_rechazada CHECK (estado <> 'RECHAZADA' OR es_rechazo),                          -- PMD-06
  CONSTRAINT ck_tc_complemento CHECK ((complemento = 'ENRIQUECIDA') = (archivo_complemento_id IS NOT NULL))   -- DEC-058 p. 3
) PARTITION BY RANGE (fecha_transaccion);
CREATE INDEX ix_tc_corte_estado ON transacciones_canonicas (corte_id, estado);                     -- PMD-03
CREATE INDEX ix_tc_liquidacion ON transacciones_canonicas (liquidacion_id);                        -- DEC-058 p. 7

CREATE TABLE partidas_estado_cuenta (
  id                   BIGINT GENERATED ALWAYS AS IDENTITY,
  archivo_id           BIGINT NOT NULL REFERENCES archivos_ingestados(id),
  cuenta_bancaria_id   BIGINT NOT NULL REFERENCES cuentas_bancarias(id),
  nro_linea            INTEGER NOT NULL CHECK (nro_linea > 0),                                    -- PMD-10 d
  fecha                DATE NOT NULL,
  tipo                 TEXT NOT NULL CHECK (tipo IN ('CREDITO','DEBITO')),
  valor                NUMERIC(14,2) NOT NULL CHECK (valor > 0),                                  -- PMD-10 f
  concepto             TEXT,
  texto_transaccion    TEXT,
  referencia_bancaria  TEXT,
  liquidacion_5d       TEXT,
  codigo_comercio      TEXT,
  clasificacion        TEXT REFERENCES marcas(codigo),                                            -- PMD-05
  estado_conciliacion  TEXT NOT NULL DEFAULT 'PENDIENTE'
                       CHECK (estado_conciliacion IN ('PENDIENTE','CONCILIADA','SIN_COINCIDENCIA','NO_TARJETAS','ANULADA')),
  raw                  JSONB NOT NULL,
  created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at           TIMESTAMPTZ NOT NULL DEFAULT now(),                                        -- PMD-11
  PRIMARY KEY (id, fecha),
  CONSTRAINT ux_pec_linea UNIQUE (archivo_id, nro_linea, fecha)                                    -- PMD-10 d
) PARTITION BY RANGE (fecha);
CREATE INDEX ix_pec_cuenta_fecha ON partidas_estado_cuenta (cuenta_bancaria_id, fecha);
CREATE INDEX ix_pec_liq5d ON partidas_estado_cuenta (liquidacion_5d) WHERE liquidacion_5d IS NOT NULL;
CREATE INDEX ix_pec_comercio ON partidas_estado_cuenta (codigo_comercio) WHERE codigo_comercio IS NOT NULL;
CREATE INDEX ix_pec_fecha_valor ON partidas_estado_cuenta (fecha, valor);
CREATE INDEX ix_pec_pendiente ON partidas_estado_cuenta (cuenta_bancaria_id, fecha) WHERE estado_conciliacion = 'PENDIENTE';

CREATE TABLE partidas_abiertas_erp (
  id                         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  archivo_id                 BIGINT NOT NULL REFERENCES archivos_ingestados(id),
  banco_id                   BIGINT REFERENCES bancos(id),
  nro_linea                  INTEGER NOT NULL CHECK (nro_linea > 0),                              -- PMD-10 d
  lote                       TEXT,
  referencia                 TEXT,
  autorizacion               TEXT,
  voucher                    TEXT,
  fecha                      DATE,
  valor                      NUMERIC(14,2) NOT NULL,
  sede                       TEXT,
  asiento_erp                TEXT,
  perfil_contable            TEXT,
  moneda                     TEXT,
  fecha_vencimiento          DATE,
  departamento               TEXT,
  texto_transaccion          TEXT,
  marca                      TEXT REFERENCES marcas(codigo),                                      -- PMD-05
  cuenta_ruc_liquidador      TEXT,
  forma_pago                 TEXT,
  aprobado_caja              TEXT,
  documento_factura          TEXT,
  medio_pago                 TEXT CHECK (medio_pago IN ('PINPAD_POS','BTPG','LINK')),
  es_manual_reclasificacion  BOOLEAN NOT NULL DEFAULT false,
  excluida_por_perfil        BOOLEAN NOT NULL DEFAULT false,
  valores_originales         JSONB,
  identidad_hash             TEXT    NOT NULL CHECK (identidad_hash ~ '^[0-9a-f]{64}$'),          -- PMD-01
  identidad_regla            TEXT    NOT NULL,                                                    -- PMD-01
  identidad_unica            BOOLEAN NOT NULL DEFAULT true,                                       -- PMD-01
  vigente                    BOOLEAN NOT NULL DEFAULT true,
  raw                        JSONB,
  created_at                 TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at                 TIMESTAMPTZ NOT NULL DEFAULT now(),                                  -- PMD-11
  CONSTRAINT ux_pax_id_identidad UNIQUE (id, identidad_hash),                                      -- PMD-01
  CONSTRAINT ux_pax_linea UNIQUE (archivo_id, nro_linea)                                           -- PMD-10 d
);
CREATE UNIQUE INDEX ux_pax_carga_identidad ON partidas_abiertas_erp (archivo_id, identidad_hash) WHERE identidad_unica;   -- PMD-01
CREATE INDEX ix_pax_voucher_lote ON partidas_abiertas_erp (voucher, lote) WHERE vigente;
CREATE INDEX ix_pax_aut_voucher ON partidas_abiertas_erp (autorizacion, voucher) WHERE vigente;
CREATE INDEX ix_pax_fecha_valor ON partidas_abiertas_erp (fecha, valor) WHERE vigente;
CREATE INDEX ix_pax_banco ON partidas_abiertas_erp (banco_id) WHERE vigente;

-- ============ Parámetros editables (D-9) ============
CREATE TABLE parametros_banco (
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  banco_id    BIGINT NOT NULL UNIQUE REFERENCES bancos(id),
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE parametros_banco_version (
  id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  parametros_banco_id  BIGINT NOT NULL REFERENCES parametros_banco(id),
  version              INTEGER NOT NULL,
  bank_pack_id         BIGINT NOT NULL REFERENCES bank_packs(id),
  contenido            JSONB NOT NULL,
  contenido_hash       TEXT NOT NULL CHECK (contenido_hash ~ '^[0-9a-f]{64}$'),                    -- PMD-10
  estado               TEXT NOT NULL CHECK (estado IN ('BORRADOR','PUBLICADO','RETIRADO')),
  vigente_desde        DATE,
  comentario           TEXT,
  creado_por           BIGINT NOT NULL REFERENCES usuarios(id),
  created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
  publicado_por        BIGINT REFERENCES usuarios(id),
  publicado_at         TIMESTAMPTZ,
  retirado_por         BIGINT REFERENCES usuarios(id),
  retirado_at          TIMESTAMPTZ,
  version_fila         INTEGER NOT NULL DEFAULT 0,
  updated_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (parametros_banco_id, version),
  CONSTRAINT ck_pbv_publicado CHECK (estado <> 'PUBLICADO'                                         -- PMD-04 i
                                     OR (vigente_desde IS NOT NULL AND publicado_por IS NOT NULL AND publicado_at IS NOT NULL)),
  CONSTRAINT ck_pbv_retirado  CHECK (estado <> 'RETIRADO' OR (retirado_por IS NOT NULL AND retirado_at IS NOT NULL))
);
CREATE UNIQUE INDEX ux_pbv_publicado_vigencia ON parametros_banco_version (parametros_banco_id, vigente_desde)
  WHERE estado = 'PUBLICADO';
CREATE INDEX ix_pbv_estado ON parametros_banco_version (parametros_banco_id, estado);

-- ============ Corridas ============
CREATE TABLE corridas (
  id                     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  banco_id               BIGINT NOT NULL REFERENCES bancos(id),
  bank_pack_id           BIGINT NOT NULL REFERENCES bank_packs(id),
  pack_version           TEXT NOT NULL,
  git_commit             TEXT NOT NULL,
  pack_hash              TEXT NOT NULL,
  schema_version         INTEGER NOT NULL,
  parametros_version_id  BIGINT REFERENCES parametros_banco_version(id),
  parametros_hash        TEXT,
  carga_reporte_id       BIGINT NOT NULL REFERENCES archivos_ingestados(id),                      -- PMD-01
  corte_id               BIGINT NOT NULL REFERENCES cortes(id),                                   -- PMD-03 (sustituye a periodo)
  tipo                   TEXT NOT NULL CHECK (tipo IN ('CONCILIACION','REPROCESO_ERRORES')),
  corrida_origen_id      BIGINT REFERENCES corridas(id),
  liquidacion_id         BIGINT REFERENCES liquidaciones(id),
  resultados             JSONB,
  estado                 TEXT NOT NULL CHECK (estado IN ('EN_EJECUCION','COMPLETADA','FALLIDA','CANCELADA','ANULADA')),   -- PMD-06
  iniciada_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
  finalizada_at          TIMESTAMPTZ,
  created_by             BIGINT NOT NULL REFERENCES usuarios(id),                                 -- PMD-11
  job_instance_id        BIGINT,                         -- DEC-058 p. 1: clave lógica de la instancia del job de Spring Batch
  version_fila           INTEGER NOT NULL DEFAULT 0,
  updated_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ux_corr_job_instance UNIQUE (job_instance_id),                                        -- DEC-058 p. 1
  CONSTRAINT ck_corr_resultados CHECK (estado <> 'COMPLETADA' OR (                                -- PMD-10 c
        (resultados -> 'version') IS NOT NULL
    AND COALESCE((resultados -> 'conteos') ?& ARRAY['conciliadas','pendientes_legitimas','propuestas_debiles',
                                                   'errores_abiertos','rechazadas','sobrantes','excluidas','total'], false)
    AND COALESCE((resultados -> 'montos')  ?& ARRAY['conciliadas','pendientes_legitimas','propuestas_debiles',
                                                   'errores_abiertos','rechazadas','sobrantes','excluidas','total'], false)
    AND COALESCE(jsonb_typeof(resultados -> 'montos' -> 'total') = 'string', false)
    AND COALESCE(jsonb_typeof(resultados -> 'cuadra_conteo') = 'boolean', false)
    AND COALESCE(jsonb_typeof(resultados -> 'cuadra_monto')  = 'boolean', false)))
);
CREATE UNIQUE INDEX ux_corr_en_ejecucion ON corridas (banco_id, corte_id) WHERE estado = 'EN_EJECUCION';   -- PMD-07
CREATE INDEX ix_corr_banco_corte ON corridas (banco_id, corte_id);
CREATE INDEX ix_corr_liq ON corridas (liquidacion_id);

CREATE TABLE corrida_archivos (
  corrida_id  BIGINT NOT NULL REFERENCES corridas(id),
  archivo_id  BIGINT NOT NULL REFERENCES archivos_ingestados(id),
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),                                                 -- PMD-11
  PRIMARY KEY (corrida_id, archivo_id)                                                            -- PMD-04 k
);
CREATE INDEX ix_corr_arch_archivo ON corrida_archivos (archivo_id);                                -- DEC-058 p. 7

-- ============ Cruces, errores, sobrantes, cálculos ============
CREATE TABLE matches (
  id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  transaccion_id    BIGINT NOT NULL,                                                              -- clave lógica (DEC-010)
  partida_erp_id    BIGINT NOT NULL,                                                              -- PMD-02: solo cuentas por cobrar
  identidad_hash    TEXT   NOT NULL,                                                              -- PMD-01
  tipo              TEXT   NOT NULL CHECK (tipo IN ('EXACTO','DEBIL','MANUAL')),
  regla_aplicada    TEXT   NOT NULL,
  bank_pack_id      BIGINT NOT NULL REFERENCES bank_packs(id),
  corrida_id        BIGINT REFERENCES corridas(id),                                               -- DEC-058 p. 1
  diferencia_valor  NUMERIC(14,2) NOT NULL DEFAULT 0,
  estado            TEXT   NOT NULL CHECK (estado IN ('PROPUESTO','CONFIRMADO','RECHAZADO','DESHECHO')),
  confirmado_por    BIGINT REFERENCES usuarios(id),
  confirmado_at     TIMESTAMPTZ,
  rechazado_por     BIGINT REFERENCES usuarios(id),                                               -- PMD-04 h
  rechazado_at      TIMESTAMPTZ,
  deshecho_por      BIGINT REFERENCES usuarios(id),                                               -- PMD-06
  deshecho_at       TIMESTAMPTZ,
  version_fila      INTEGER NOT NULL DEFAULT 0,
  created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT fk_match_cxc FOREIGN KEY (partida_erp_id, identidad_hash)
    REFERENCES partidas_abiertas_erp (id, identidad_hash),
  CONSTRAINT ck_match_confirmacion_humana CHECK (estado <> 'CONFIRMADO' OR tipo = 'EXACTO'
                                                 OR (confirmado_por IS NOT NULL AND confirmado_at IS NOT NULL)),
  CONSTRAINT ck_match_rechazo  CHECK (estado <> 'RECHAZADO' OR (rechazado_por IS NOT NULL AND rechazado_at IS NOT NULL)),
  CONSTRAINT ck_match_deshecho CHECK (estado <> 'DESHECHO'  OR (deshecho_por  IS NOT NULL AND deshecho_at  IS NOT NULL)),
  CONSTRAINT ck_match_corrida  CHECK ((tipo = 'MANUAL') = (corrida_id IS NULL))                    -- DEC-058 p. 1
);
CREATE INDEX ix_match_tx ON matches (transaccion_id);                                              -- DEC-058 p. 7: también fuera de los vivos
CREATE UNIQUE INDEX ux_match_tx_vivo  ON matches (transaccion_id) WHERE estado IN ('PROPUESTO','CONFIRMADO');
CREATE UNIQUE INDEX ux_match_cxc_vivo ON matches (identidad_hash) WHERE estado IN ('PROPUESTO','CONFIRMADO');

CREATE TABLE errores_conciliacion (
  id                    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  transaccion_id        BIGINT NOT NULL,                                                          -- clave lógica (DEC-010)
  origen                TEXT NOT NULL CHECK (origen IN ('CORRIDA','PERSONA')),                    -- DEC-058 p. 1 (AP-180)
  corrida_id            BIGINT REFERENCES corridas(id),                                           -- DEC-058 p. 1
  ciclo_id              BIGINT REFERENCES liquidaciones(id),
  corte_id              BIGINT NOT NULL REFERENCES cortes(id),                                    -- PMD-03 (sustituye a periodo)
  motivo                TEXT NOT NULL REFERENCES motivos_error(codigo),                           -- PMD-05
  detalle               TEXT,
  candidatos            JSONB,                                                                    -- PMD-05
  justificacion         TEXT,                                                                     -- PMD-06
  estado                TEXT NOT NULL CHECK (estado IN ('ABIERTO','EN_INVESTIGACION','EN_REPROCESO','RESUELTO_MATCH','RESUELTO_SOBRANTE','DESCARTADO')),
  intentos_reproceso    INTEGER NOT NULL DEFAULT 0,
  ultimo_reproceso_at   TIMESTAMPTZ,
  resuelto_match_id     BIGINT REFERENCES matches(id),
  asignado_a            BIGINT REFERENCES usuarios(id),
  resuelto_por          BIGINT REFERENCES usuarios(id),                                           -- PMD-11
  version_fila          INTEGER NOT NULL DEFAULT 0,
  created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
  resuelto_at           TIMESTAMPTZ,
  CONSTRAINT ck_err_descarte CHECK (estado <> 'DESCARTADO' OR justificacion IS NOT NULL),
  CONSTRAINT ck_err_resuelto CHECK (estado NOT IN ('RESUELTO_MATCH','RESUELTO_SOBRANTE','DESCARTADO')
                                    OR (resuelto_por IS NOT NULL AND resuelto_at IS NOT NULL)),
  CONSTRAINT ck_err_corrida CHECK ((origen = 'CORRIDA') = (corrida_id IS NOT NULL))                 -- DEC-058 p. 1
);
CREATE INDEX ix_err_corte_abiertos ON errores_conciliacion (corte_id)
  WHERE estado NOT IN ('RESUELTO_MATCH','RESUELTO_SOBRANTE','DESCARTADO');
CREATE INDEX ix_err_tx ON errores_conciliacion (transaccion_id);
CREATE UNIQUE INDEX ux_err_tx_abierto ON errores_conciliacion (transaccion_id)
  WHERE estado NOT IN ('RESUELTO_MATCH','RESUELTO_SOBRANTE','DESCARTADO');

CREATE TABLE sobrantes (
  id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  transaccion_id       BIGINT NOT NULL,                                                           -- clave lógica (DEC-010)
  origen               TEXT NOT NULL CHECK (origen IN ('CORRIDA','PERSONA')),                     -- DEC-058 p. 1 (AP-180)
  corrida_id           BIGINT REFERENCES corridas(id),                                            -- DEC-058 p. 1
  error_id             BIGINT REFERENCES errores_conciliacion(id),                                -- DEC-058 p. 6: único puntero
  banco_liquidador_id  BIGINT NOT NULL REFERENCES bancos(id),
  texto_transaccion    TEXT NOT NULL,
  valor                NUMERIC(14,2) NOT NULL,
  estado               TEXT NOT NULL CHECK (estado IN ('REGISTRADO','EXPORTADO','CONTABILIZADO','RECLAMADO','DEVUELTO','ANULADO')),
  reclamo_detalle      JSONB,
  version_fila         INTEGER NOT NULL DEFAULT 0,
  created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ck_sob_corrida CHECK ((origen = 'CORRIDA') = (corrida_id IS NOT NULL))                 -- DEC-058 p. 1
);
CREATE UNIQUE INDEX ux_sobrante_tx_vivo ON sobrantes (transaccion_id) WHERE estado <> 'ANULADO';   -- PMD-06
CREATE UNIQUE INDEX ux_sobrante_error_vivo ON sobrantes (error_id)                                 -- DEC-058 p. 6: un sobrante vivo por error
  WHERE error_id IS NOT NULL AND estado <> 'ANULADO';

CREATE TABLE calculos (
  id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  transaccion_id  BIGINT,                                                                         -- clave lógica (DEC-010)
  liquidacion_id  BIGINT REFERENCES liquidaciones(id),
  concepto        TEXT NOT NULL CHECK (concepto IN ('COMISION','IVA','RENTA','FINANCIAMIENTO_EXCLUIDO','AJUSTE_CENTAVOS')),
  base            NUMERIC(14,2) NOT NULL,
  tasa            NUMERIC(7,4) CHECK (tasa IS NULL OR tasa BETWEEN 0 AND 100),                    -- PMD-10 a
  valor           NUMERIC(14,2) NOT NULL,
  bank_pack_id    BIGINT NOT NULL REFERENCES bank_packs(id),
  corrida_id      BIGINT NOT NULL REFERENCES corridas(id),                                        -- DEC-058 p. 1 y 2
  regla           TEXT NOT NULL,
  vigente         BOOLEAN NOT NULL DEFAULT true,
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ck_calc_ambito CHECK (transaccion_id IS NOT NULL OR liquidacion_id IS NOT NULL)
);
CREATE UNIQUE INDEX ux_calc_tx_vigente  ON calculos (transaccion_id, concepto) WHERE vigente AND transaccion_id IS NOT NULL;   -- PMD-04 e
CREATE UNIQUE INDEX ux_calc_liq_vigente ON calculos (liquidacion_id, concepto) WHERE vigente AND transaccion_id IS NULL;

-- ============ Conciliación contra el estado de cuenta (PMD-02) ============
CREATE TABLE cruces_bancarios (
  id                     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  banco_id               BIGINT NOT NULL REFERENCES bancos(id),
  corrida_id             BIGINT REFERENCES corridas(id),
  naturaleza             TEXT   NOT NULL CHECK (naturaleza IN ('CREDITO','DEBITO')),
  tipo                   TEXT   NOT NULL CHECK (tipo IN ('EXACTO','DEBIL','MANUAL')),
  regla_aplicada         TEXT   NOT NULL,
  bank_pack_id           BIGINT NOT NULL REFERENCES bank_packs(id),
  importe_liquidaciones  NUMERIC(14,2) NOT NULL CHECK (importe_liquidaciones > 0),
  importe_movimientos    NUMERIC(14,2) NOT NULL CHECK (importe_movimientos > 0),
  diferencia             NUMERIC(14,2) GENERATED ALWAYS AS (importe_movimientos - importe_liquidaciones) STORED,
  estado                 TEXT   NOT NULL CHECK (estado IN ('PROPUESTO','CONFIRMADO','RECHAZADO','DESHECHO')),
  confirmado_por         BIGINT REFERENCES usuarios(id),
  confirmado_at          TIMESTAMPTZ,
  rechazado_por          BIGINT REFERENCES usuarios(id),
  rechazado_at           TIMESTAMPTZ,
  deshecho_por           BIGINT REFERENCES usuarios(id),
  deshecho_at            TIMESTAMPTZ,
  version_fila           INTEGER NOT NULL DEFAULT 0,
  created_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ux_cb_id_naturaleza_estado UNIQUE (id, naturaleza, estado),
  CONSTRAINT ck_cb_confirmacion CHECK (estado <> 'CONFIRMADO' OR tipo = 'EXACTO'
                                       OR (confirmado_por IS NOT NULL AND confirmado_at IS NOT NULL)),
  CONSTRAINT ck_cb_rechazo  CHECK (estado <> 'RECHAZADO' OR (rechazado_por IS NOT NULL AND rechazado_at IS NOT NULL)),
  CONSTRAINT ck_cb_deshecho CHECK (estado <> 'DESHECHO'  OR (deshecho_por  IS NOT NULL AND deshecho_at  IS NOT NULL))
);

CREATE TABLE cruce_bancario_liquidaciones (
  id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  cruce_bancario_id  BIGINT NOT NULL,
  naturaleza         TEXT   NOT NULL,
  estado             TEXT   NOT NULL,
  liquidacion_id     BIGINT NOT NULL REFERENCES liquidaciones(id),
  importe_aplicado   NUMERIC(14,2) NOT NULL CHECK (importe_aplicado > 0),
  created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT fk_cbl_cabecera FOREIGN KEY (cruce_bancario_id, naturaleza, estado)
    REFERENCES cruces_bancarios (id, naturaleza, estado) ON UPDATE CASCADE,
  CONSTRAINT ux_cbl_par UNIQUE (cruce_bancario_id, liquidacion_id)
);
CREATE UNIQUE INDEX ux_cbl_vivo ON cruce_bancario_liquidaciones (liquidacion_id, naturaleza)
  WHERE estado IN ('PROPUESTO','CONFIRMADO');

CREATE TABLE cruce_bancario_partidas (
  id                        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  cruce_bancario_id         BIGINT NOT NULL,
  naturaleza                TEXT   NOT NULL,
  estado                    TEXT   NOT NULL,
  partida_estado_cuenta_id  BIGINT NOT NULL,                                                      -- clave lógica (DEC-010)
  importe_aplicado          NUMERIC(14,2) NOT NULL CHECK (importe_aplicado > 0),
  created_at                TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT fk_cbp_cabecera FOREIGN KEY (cruce_bancario_id, naturaleza, estado)
    REFERENCES cruces_bancarios (id, naturaleza, estado) ON UPDATE CASCADE,
  CONSTRAINT ux_cbp_par UNIQUE (cruce_bancario_id, partida_estado_cuenta_id)
);
CREATE UNIQUE INDEX ux_cbp_vivo ON cruce_bancario_partidas (partida_estado_cuenta_id)
  WHERE estado IN ('PROPUESTO','CONFIRMADO');

-- ============ Exportación al ERP (BC) ============
CREATE TABLE exportaciones_erp (
  id                     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  grupo_export           UUID NOT NULL,
  banco_id               BIGINT NOT NULL REFERENCES bancos(id),
  liquidacion_id         BIGINT REFERENCES liquidaciones(id),
  corte_id               BIGINT NOT NULL REFERENCES cortes(id),                                   -- PMD-03
  plantilla              TEXT NOT NULL CHECK (plantilla IN ('CXC','ACREDITACIONES','DEBITOS','COMBINADA','OTRAS_CXP')),
  fecha_contable         DATE NOT NULL,
  ruta_archivo           TEXT NOT NULL,
  hash_sha256            TEXT NOT NULL CHECK (hash_sha256 ~ '^[0-9a-f]{64}$'),                     -- PMD-10
  total_lineas           INTEGER NOT NULL,
  total_valor            NUMERIC(14,2) NOT NULL,
  estado                 TEXT NOT NULL CHECK (estado IN ('GENERADA','DEPOSITADA','CONTABILIZADA','FALLIDA','ANULADA')),
  numero_documento_erp   TEXT,
  contabilizado_at       TIMESTAMPTZ,
  error_detalle          TEXT,
  destino                TEXT NOT NULL DEFAULT 'BC' CHECK (destino IN ('BC')),
  parametros_version_id  BIGINT REFERENCES parametros_banco_version(id),
  bank_pack_id           BIGINT NOT NULL REFERENCES bank_packs(id),
  created_by             BIGINT NOT NULL REFERENCES usuarios(id),                                 -- PMD-11
  created_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
  version_fila           INTEGER NOT NULL DEFAULT 0,
  updated_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ck_exp_contabilizada CHECK (estado <> 'CONTABILIZADA'                                -- PMD-04 f
                                         OR (numero_documento_erp IS NOT NULL AND contabilizado_at IS NOT NULL)),
  CONSTRAINT ck_exp_fallida CHECK (estado <> 'FALLIDA' OR error_detalle IS NOT NULL)
);
CREATE INDEX ix_exp_grupo ON exportaciones_erp (grupo_export);
CREATE INDEX ix_exp_banco_fecha ON exportaciones_erp (banco_id, fecha_contable);
CREATE INDEX ix_exp_vivas ON exportaciones_erp (estado) WHERE estado NOT IN ('CONTABILIZADA','ANULADA');
CREATE INDEX ix_exp_corte ON exportaciones_erp (corte_id);
-- Solo si P-OCT-01 confirma un documento de BC por archivo (PMD-04 g):
-- CREATE UNIQUE INDEX ux_exp_documento ON exportaciones_erp (numero_documento_erp) WHERE numero_documento_erp IS NOT NULL;

CREATE TABLE exportacion_detalle (
  id                        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  exportacion_id            BIGINT NOT NULL REFERENCES exportaciones_erp(id),
  transaccion_id            BIGINT,                                                               -- clave lógica (DEC-010)
  sobrante_id               BIGINT REFERENCES sobrantes(id),
  partida_estado_cuenta_id  BIGINT,                                                               -- clave lógica (DEC-010)
  nro_linea                 INTEGER NOT NULL,
  contenido                 JSONB NOT NULL,
  anulada                   BOOLEAN NOT NULL DEFAULT false,
  created_at                TIMESTAMPTZ NOT NULL DEFAULT now(),                                   -- PMD-11
  CONSTRAINT ck_expdet_un_origen CHECK (num_nonnulls(transaccion_id, sobrante_id, partida_estado_cuenta_id) = 1),   -- PMD-04 b
  CONSTRAINT ux_expdet_linea UNIQUE (exportacion_id, nro_linea)                                    -- PMD-04 d
);
CREATE UNIQUE INDEX ux_expdet_tx ON exportacion_detalle (transaccion_id) WHERE transaccion_id IS NOT NULL AND NOT anulada;
CREATE UNIQUE INDEX ux_expdet_sobrante ON exportacion_detalle (sobrante_id) WHERE sobrante_id IS NOT NULL AND NOT anulada;
CREATE UNIQUE INDEX ux_expdet_pec ON exportacion_detalle (partida_estado_cuenta_id)              -- PMD-04 c
  WHERE partida_estado_cuenta_id IS NOT NULL AND NOT anulada;

-- ============ Trazabilidad ============
CREATE TABLE auditoria (
  id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  usuario_id   BIGINT NOT NULL REFERENCES usuarios(id),
  accion       TEXT NOT NULL REFERENCES acciones_auditoria(codigo),                               -- PMD-05
  tabla        TEXT,                                                                              -- PMD-11
  registro_id  BIGINT,                                                                            -- PMD-11
  antes        JSONB,
  despues      JSONB,
  contexto     JSONB,
  created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ck_aud_objeto CHECK ((tabla IS NULL) = (registro_id IS NULL))
);
CREATE INDEX ix_aud_registro ON auditoria (tabla, registro_id, created_at);
CREATE INDEX ix_aud_usuario ON auditoria (usuario_id, created_at);
CREATE INDEX ix_aud_brin ON auditoria USING BRIN (created_at);

CREATE TABLE facturas_comision_sri (
  id                       BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  banco_id                 BIGINT NOT NULL REFERENCES bancos(id),
  numero_autorizacion_sri  TEXT NOT NULL UNIQUE,
  fecha_emision            DATE,
  base                     NUMERIC(14,2),
  iva                      NUMERIC(14,2),
  total                    NUMERIC(14,2),
  ruta_pdf                 TEXT,
  ruta_xml                 TEXT,
  estado                   TEXT NOT NULL CHECK (estado IN ('DESCARGADA','REGISTRADA_CXP','LIQUIDADA')),
  diferencia_vs_debitos    NUMERIC(14,2),
  version_fila             INTEGER NOT NULL DEFAULT 0,
  created_at               TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at               TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE exportables_excel (
  id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  corrida_id    BIGINT REFERENCES corridas(id),
  banco_id      BIGINT REFERENCES bancos(id),
  periodo       TEXT,
  tipo          TEXT NOT NULL CHECK (tipo IN ('CONCILIADO_PERIODO','ERRORES_NO_CRUZADOS')),
  ruta_archivo  TEXT NOT NULL,
  hash_sha256   TEXT NOT NULL CHECK (hash_sha256 ~ '^[0-9a-f]{64}$'),                              -- PMD-10
  total_filas   INTEGER NOT NULL,
  created_by    BIGINT NOT NULL REFERENCES usuarios(id),                                          -- PMD-11
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ck_xls_ambito CHECK (corrida_id IS NOT NULL OR (banco_id IS NOT NULL AND periodo IS NOT NULL))
);

-- Histórico consultable (PMD-03: el rango del corte sustituye a periodo)
CREATE VIEW v_historico_corridas AS
  SELECT 'CORRIDA'::text AS tipo_evento, c.id AS registro_id, c.banco_id, c.estado,
         c.iniciada_at AS ocurrido_at, co.fecha_desde::text || ' a ' || co.fecha_hasta::text AS detalle
    FROM corridas c JOIN cortes co ON co.id = c.corte_id
  UNION ALL
  SELECT 'ARCHIVO', a.id, a.banco_id, a.estado, a.recibido_at, a.nombre_original FROM archivos_ingestados a
  UNION ALL
  SELECT 'DESCARGA_RPA', d.id, d.banco_id, d.estado, d.iniciada_at, d.motivo_fallo FROM descargas_rpa d
  UNION ALL
  SELECT 'EXPORTABLE_EXCEL', x.id, x.banco_id, x.tipo, x.created_at, x.ruta_archivo FROM exportables_excel x;
