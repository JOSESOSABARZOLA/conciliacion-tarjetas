/**
 * Tipos de las operaciones que usa el panel, transcritos a mano del contrato (contrato/openapi/conciliacion-api-v1.yaml);
 * cada uno cita la versión de la que viene, hasta la 0.8.0-borrador. Se sustituyen por los generados cuando se apruebe el generador de tipos.
 */

/** Importe como texto con punto y dos decimales: se muestra, nunca se calcula (R-10). */
export type Dinero = string;

export interface UsuarioActual {
  id: number;
  nombre: string;
  email: string;
  rol: string;
  bancosPreferidos: number[];
  /** Debe cambiar su contraseña antes de seguir (0.39.0-borrador; DEC-075). Siempre falso en el perfil local. */
  cambiarClave: boolean;
}

/** `ModoDeAcceso` (OPA-093; 0.39.0-borrador): qué pide el panel para entrar. */
export interface ModoDeAcceso {
  modo: 'PRUEBA' | 'CONTRASENA';
  /** Solo con `CONTRASENA`. */
  claveLongitudMinima?: number;
}

/** Los roles de persona que se pueden asignar (SEC-015: nunca `SISTEMA`). */
export type RolDePersona = 'ANALISTA' | 'CONTADORA' | 'AUDITOR' | 'ADMIN';

/** `Usuario` (OPA-070 a OPA-072; 0.39.0-borrador): sin contraseña ni huella. */
export interface Usuario {
  id: number;
  email: string;
  nombre: string;
  rol: RolDePersona;
  activo: boolean;
  /** Bloqueado ahora por intentos fallidos (AP-516). */
  bloqueado: boolean;
  bloqueadoHasta: string | null;
  cambiarClave: boolean;
}

/** El cuerpo de `postUsuarios`; `claveTemporal`, obligatoria fuera del perfil local. */
export interface UsuarioNuevo {
  email: string;
  nombre: string;
  rol: RolDePersona;
  activo: boolean;
  claveTemporal?: string;
}

/** El cuerpo de `patchUsuariosX`: lo que no va no cambia. */
export type UsuarioCambio = Partial<UsuarioNuevo>;

export interface Banco {
  id: number;
  codigo: string;
  nombre: string;
  esAdquirente: boolean;
  esReceptor: boolean;
  marcas: string[];
}

export type TipoDeArchivo = 'LIQUIDACION' | 'PARTIDAS_ABIERTAS_ERP' | 'ESTADO_CUENTA';

/** Un archivo rechazado de una entrega o de un corte, con su motivo (contrato 0.35.0-borrador, AP-407). */
export interface ArchivoRechazado {
  id: number;
  nombre: string;
  motivo: string;
}

/** 201 de POST /archivos: recibido y validado; el reporte del ERP, además, cargado. */
export interface ArchivoCargado {
  id: number;
  estado: string;
  totalRegistros: number;
  totalMonto: Dinero;
  /** Los archivos del ZIP que no se aceptaron, aunque la entrega sea válida. */
  rechazados: ArchivoRechazado[];
}

/** 200 de POST /archivos: repetido o rechazado. */
export interface ArchivoNoProcesado {
  estado: 'DUPLICADO' | 'RECHAZADO';
  archivoOriginalId?: number;
  cargadoAt?: string;
  quePaso?: string;
  porQue?: string;
  queHacer?: string;
  /** En un ZIP rechazado, sus archivos rechazados. */
  rechazados?: ArchivoRechazado[];
}

export interface CorteDeBanco {
  corteId: number;
  bancoId: number;
  fechaDesde: string;
  fechaHasta: string;
  /**
   * La fecha del vale más antiguo y la del más reciente, tal como constan en los archivos (contrato 0.36.0-borrador;
   * AP-442). Es lo que se muestra como fechas del corte: `fechaDesde` y `fechaHasta` son la semana con que se cruzan el
   * estado de cuenta y los reportes, que no consta en ningún archivo. Nulas mientras el corte no está preparado (AP-444).
   */
  valesDesde: string | null;
  valesHasta: string | null;
  estado: 'ABIERTO' | 'CONCILIADO_BANCO' | 'CERRADO';
  insumosPorConciliar: number;
  ultimaCorridaId: number | null;
  ultimaCorridaEstado: string | null;
}

/** Qué etapa lanza POST /corridas (contrato 0.20.0-borrador, AP-293): preparar el corte o conciliarlo con AX. */
export type EtapaDeCorrida = 'PREPARAR' | 'CONCILIAR';

export interface CorridaLanzada {
  corridaId: number;
  estado: string;
  /** Si ya corren todas las que se permiten a la vez, espera su turno (contrato 0.31.0-borrador, AP-391). */
  enCola: boolean;
  /** Su lugar en la cola, desde 1; nulo si no está en cola. */
  posicionEnCola: number | null;
  /** Cuántas corridas corren ahora; nulo si no está en cola. */
  corriendo: number | null;
}

export interface ResultadosDeCorrida {
  conciliadas: number;
  pendientesLegitimas: number;
  erroresAbiertos: number;
  sobrantes: number;
  excluidos: number;
  rechazadas: number;
  propuestasDebiles: number;
  /** Vales de liquidaciones que el banco todavía no pagó; no se cruzan con AX (0.20.0-borrador, AP-293). */
  esperandoBanco: number;
  totalRegistros: number;
  totalMonto: Dinero;
  diferencia: { conteo: number; monto: Dinero };
  avisos: string[];
  ecuacionOk: boolean;
}

export interface InsumoDeCorrida {
  archivoId: number;
  nombre: string;
  tipo: string;
  hash: string;
  recibidoAt: string;
}

/** Los términos de la ecuación de control en importe (`montos` de la corrida, contrato 0.7.0-borrador, AP-220). */
export interface MontosDeCorrida {
  conciliadas: Dinero;
  pendientesLegitimas: Dinero;
  erroresAbiertos: Dinero;
  sobrantes: Dinero;
  excluidos: Dinero;
  rechazadas: Dinero;
  propuestasDebiles: Dinero;
  esperandoBanco: Dinero;
}

export interface Corrida {
  id: number;
  tipo: string;
  estado: string;
  packVersion: string;
  gitCommit: string;
  iniciadaAt: string;
  finalizadaAt: string | null;
  resultados: ResultadosDeCorrida | null;
  /** Nulo si la corrida no terminó (0.7.0-borrador, AP-220). */
  montos: MontosDeCorrida | null;
  /** Porcentaje con dos decimales; nulo si no terminó o no tiene vales (0.7.0-borrador, AP-220). */
  pctCruce: string | null;
  desglose: { comision: Dinero; iva: Dinero; renta: Dinero };
  insumos: InsumoDeCorrida[];
}

export interface ResumenDeErrores {
  pendientes: number;
  resueltos: number;
  porMotivo: {
    motivo: string;
    etiqueta: string;
    cantidad: number;
    monto: Dinero;
    accionSugerida: string | null;
    /** Cuántos hay de cada causa en «Sin registro»; vacía en los demás (contrato 0.34.0-borrador, AP-405). */
    causas: { causa: CausaDeError; etiqueta: string; cantidad: number }[];
  }[];
}

/** Por qué un vale no tiene registro en AX, como en el archivo de rechazados del banco (AP-405). */
export type CausaDeError =
  | 'AMBIGUO'
  | 'SOLO_FECHA'
  | 'COBRO_DIVIDIDO'
  | 'VALOR_DISTINTO'
  | 'VALE_DISTINTO'
  | 'SIN_REGISTRO_AX';

/** Un error de la bandeja (`Error`, contrato 0.9.0-borrador, AP-223). */
export interface ErrorDeConciliacion {
  id: number;
  transaccionId: number;
  voucher: string | null;
  lote: string | null;
  autorizacion: string | null;
  valorBanco: Dinero | null;
  valorAx: Dinero | null;
  diferencia: Dinero | null;
  /**
   * Solo con la causa `VALOR_DISTINTO`: el importe del registro parecido del ERP y su diferencia con el vale. No es una
   * cuenta candidata: solo informa (0.40.0-borrador; AP-536).
   */
  valorParecido: Dinero | null;
  diferenciaParecida: Dinero | null;
  motivo: string;
  /** Solo en un error sin registro que sigue en la bandeja (AP-405). */
  causa: CausaDeError | null;
  diagnostico: { quePaso: string | null; porQue: string | null; queHacer: string | null };
  accionesDisponibles: AccionDeError[];
  estado: string;
  corridaResolucionId: number | null;
  asignadoA: { id: number; nombre: string } | null;
}

export type AccionDeError =
  | 'RECLASIFICAR'
  | 'ACEPTAR_AJUSTE'
  | 'MARCAR_INVESTIGACION'
  | 'CORREGIR_VOUCHER'
  | 'DERIVAR_SOBRANTE'
  | 'DESCARTAR'
  /** Conciliar una partida en varias líneas con todas ellas (AP-364; contrato 0.25.0-borrador). */
  | 'CONCILIAR_VARIAS_LINEAS';

/** Qué importe lleva al ERP el vale de una diferencia aceptada (AP-367; contrato 0.26.0-borrador). */
export type ImporteAlErp = 'VALE' | 'CXC';

/** 200 de POST /errores/acciones: lo que se aplicó y lo que no, fila por fila (contrato 0.9.0-borrador). */
export interface ResultadoDeAcciones {
  aplicados: { errorId: number; estado: string }[];
  rechazados: { errorId: number; quePaso: string; porQue: string }[];
}

/** 202 de POST /cortes/{id}/reproceso. */
export interface ReprocesoLanzado {
  corridaId: number;
  tipo: string;
  alcance: number;
}

export interface Pagina<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface ArchivoAlErp {
  id: number;
  plantilla: string;
  nombre: string;
  totalLineas: number;
  totalValor: Dinero;
  hash: string;
  estado: string;
}

export interface ExportacionGenerada {
  grupoExport: string;
  archivos: ArchivoAlErp[];
}

/** El error de la API (RFC 9457 con los campos del contrato). */
export interface Problema {
  status: number;
  codigo: string;
  quePaso: string;
  porQue?: string;
  queHacer?: string;
  detalles?: { campo: string; mensaje: string }[];
  requestId?: string;
}

/** Semáforo de una tarjeta del tablero; la regla es provisional (Q-32). */
export type Semaforo = 'VERDE' | 'AMARILLO' | 'ROJO';

/** Una tarjeta de GET /dashboard: el corte de un liquidador en la semana consultada. */
/** Por qué el semáforo no está en verde (0.40.0-borrador; AP-536). */
export type CausaDelSemaforo = 'CORRIDA_FALLIDA' | 'NO_CUADRA' | 'SIN_CORRIDA' | 'CON_ERRORES';

export interface TarjetaDeBanco {
  bancoId: number;
  semaforo: Semaforo;
  /** Nula si el semáforo está en verde. */
  causaSemaforo: CausaDelSemaforo | null;
  estadoCorte: string;
  fechaDesde: string;
  fechaHasta: string;
  /**
   * La fecha del vale más antiguo y la del más reciente, tal como constan en los archivos (contrato 0.36.0-borrador;
   * AP-442). Es lo que se muestra como fechas del corte: `fechaDesde` y `fechaHasta` son la semana con que se cruzan el
   * estado de cuenta y los reportes, que no consta en ningún archivo. Nulas mientras el corte no está preparado (AP-444).
   */
  valesDesde: string | null;
  valesHasta: string | null;
  corteId: number;
  /** Porcentaje con dos decimales, como texto; nulo si el corte aún no tiene una corrida completada. */
  pctCruce: string | null;
  errores: number;
  debiles: number;
  sobrantes: number;
  /** Nulo mientras no se registre el documento del ERP de la exportación. */
  numeroDiarioAx: string | null;
  /** Nulo si no hay ningún estado de cuenta cargado o el corte no tiene liquidaciones (AP-286). */
  estadoCuenta: EstadoDeCuentaDeLaTarjeta | null;
}

/** Las liquidaciones del corte frente al estado de cuenta, para la tarjeta del tablero (contrato 0.19.0-borrador). */
export interface EstadoDeCuentaDeLaTarjeta {
  liquidaciones: number;
  /** Confirmadas por una persona, con o sin una diferencia aceptada. */
  conciliadas: number;
  semaforo: { verde: number; amarillo: number; rojo: number; gris: number };
}

export interface TrabajoPendiente {
  /** `LIQUIDACIONES_POR_DECIDIR`, `LIQUIDACIONES_SIN_PAGO` (0.40.0-borrador), `ERRORES` o `DEBILES`. */
  tipo: string;
  bancoId: number;
  corteId: number;
  cantidad: number;
}

/** 200 de GET /dashboard. Las alertas aún no tienen estructura en el contrato. */
export interface Tablero {
  alertas: unknown[];
  tarjetas: TarjetaDeBanco[];
  trabajoPendiente: TrabajoPendiente[];
}

/** Un archivo recibido (`Archivo` del contrato 0.6.0-borrador): lo que no tiene valor llega nulo (D-01). */
export interface ArchivoRecibido {
  id: number;
  bancoId: number | null;
  bankPackId: number | null;
  tipo: string;
  origen: string;
  descargaRpaId: number | null;
  nombreOriginal: string;
  hashSha256: string;
  tamanoBytes: number;
  archivoPadreId: number | null;
  estado: string;
  errorDetalle: string | null;
  totalRegistros: number | null;
  totalMonto: Dinero | null;
  recibidoAt: string;
  procesadoAt: string | null;
  cargadoPor: string;
  corridaIds: number[];
}

export interface FiltrosDeArchivos {
  bancoId: number | null;
  tipo: string | null;
  estado: string | null;
}

/** Una corrida en una lista (`CorridaResumen`, contrato 0.7.0-borrador). */
export interface CorridaResumen {
  id: number;
  bancoId: number;
  corteId: number;
  /** `PREPARACION`: la etapa 1 (0.20.0-borrador, AP-293). */
  tipo: 'PREPARACION' | 'CONCILIACION' | 'REPROCESO_ERRORES';
  estado: string;
  iniciadaAt: string;
  finalizadaAt: string | null;
  cuadra: boolean | null;
  pctCruce: string | null;
}

/** 200 de GET /cortes/{id}. */
export interface CorteDetalle {
  corteId: number;
  bancoId: number;
  fechaDesde: string;
  fechaHasta: string;
  /**
   * La fecha del vale más antiguo y la del más reciente, tal como constan en los archivos (contrato 0.36.0-borrador;
   * AP-442). Es lo que se muestra como fechas del corte: `fechaDesde` y `fechaHasta` son la semana con que se cruzan el
   * estado de cuenta y los reportes, que no consta en ningún archivo. Nulas mientras el corte no está preparado (AP-444).
   */
  valesDesde: string | null;
  valesHasta: string | null;
  estado: 'ABIERTO' | 'CONCILIADO_BANCO' | 'CERRADO';
  estadoCorte: string;
  transitoria: Dinero | null;
  numeroDiarioAx: string[];
  liquidaciones: { numeroLiquidacion: string | null; fechaCorte: string | null }[];
  checklistCierre: {
    /** Contados ahora, no en la última corrida (AP-327). */
    erroresAbiertos: number;
    /** Lo que suman ahora los vales de esos errores, con el criterio de la bandeja (contrato 0.29.0-borrador; AP-375). */
    montoErroresAbiertos: Dinero;
    debilesPendientes: number;
    sobrantesSinExportar: number;
    exportacionesContabilizadas: boolean;
    transitoriaCero: boolean | null;
    /** Vales de liquidaciones que el banco todavía no pagó: el corte no se cierra con ellos (D-P4, provisional, Q-113). */
    valesEsperandoBanco: number;
  };
  etapas: EtapasDelCorte;
  corridas: CorridaResumen[];
  /** Los de las entregas del corte que siguen rechazados: con alguno, el corte está incompleto (AP-407). */
  archivosRechazados: ArchivoRechazado[];
}

/** Las tres etapas del corte (`etapas`, contrato 0.20.0-borrador, AP-293; 0.21.0-borrador, AP-296). */
export interface EtapasDelCorte {
  /** Hay una preparación completada y ningún archivo validado del corte espera la suya. */
  preparada: boolean;
  /** El corte está preparado, hay estado de cuenta con créditos en sus fechas (AP-411) y ninguna liquidación espera una decisión. */
  bancoListo: boolean;
  /** Por cruzar, propuestas o con otro monto; varias acreditaciones no cuenta (AP-295). */
  liquidacionesPorDecidir: number;
  /** Con varias acreditaciones posibles: no frenan la etapa 3, pero sus vales esperan al banco (AP-296). */
  liquidacionesPorRevisar: number;
  /** Hay una conciliación completada después de la última preparación. */
  conciliada: boolean;
  valesEsperandoBanco: number;
}

/** 200 de GET /corridas/{id}/progreso (`Progreso`, contrato 0.8.0-borrador, AP-221; la cola, 0.31.0-borrador). */
export interface Progreso {
  corridaId: number;
  estado: string;
  paso: string;
  pasoEtiqueta: string;
  procesados: number;
  total: number;
  /** Entero de 0 a 100, hacia abajo: 100 solo cuando el paso terminó. */
  porcentaje: number;
  etaSegundos: number | null;
  iniciadaAt: string;
  actualizadoAt: string;
  error: string | null;
  /**
   * Espera su turno porque ya corren todas las que se permiten a la vez: sigue EN_EJECUCION, en el primer paso y sin
   * avance hasta que entre (contrato 0.31.0-borrador, AP-391).
   */
  enCola: boolean;
  /** Su lugar en la cola, desde 1; nulo si no está en cola. */
  posicionEnCola: number | null;
  /** Cuántas corridas corren ahora; nulo si no está en cola. */
  corriendo: number | null;
}

/** Una fila de GET /cortes/{id}/transacciones (contrato 0.8.0-borrador). */
export interface TransaccionDelCorte {
  /** Para abrir su detalle (OPA-086; contrato 0.22.0-borrador, AP-302). */
  transaccionId: number;
  liquidacion: string | null;
  voucher: string | null;
  lote: string | null;
  autorizacion: string | null;
  marca: string | null;
  valorBruto: Dinero;
  comision: Dinero | null;
  estado: string;
  numeroDiarioAx: string | null;
}

/** Los filtros del detalle voucher a voucher; una lista vacía o un nulo es «sin filtro». */
export interface FiltrosDeTransacciones {
  estados: string[];
  marca: string | null;
  texto: string | null;
}

/** Un sobrante de GET /sobrantes (contrato 0.10.0-borrador, AP-225). */
export interface Sobrante {
  id: number;
  fecha: string;
  valor: Dinero;
  bancoLiquidador: string;
  textoTransaccion: string;
  /** Las comprobaciones de VF-28 sobre su vale. */
  verificacion: { sinCruce: boolean; sinCuentaPorCobrar: boolean; sinPropuestaDebil: boolean };
  estado: string;
  numeroDiarioAx: string | null;
  /** Su vale, y el corte de su error de origen con su estado; nulos si no nació de un error (0.40.0-borrador; AP-536). */
  transaccionId: number;
  corteId: number | null;
  estadoCorte: string | null;
}

/** 200 de POST /sobrantes/derivar. */
export interface SobrantesDerivados {
  derivados: { sobranteId: number; estado: string }[];
}

/**
 * El semáforo de una liquidación frente al estado de cuenta, con tolerancia cero (contrato 0.17.0-borrador, AP-277):
 * VERDE cuadra o una persona aceptó su diferencia; AMARILLO hay que decidir; ROJO falta el pago; GRIS se paga el mes
 * siguiente.
 */
export type SemaforoContraEstadoDeCuenta = 'VERDE' | 'AMARILLO' | 'ROJO' | 'GRIS';

/**
 * El control del corte contra el estado de cuenta (contrato 0.19.0-borrador; AP-286): lo que debe llegar, lo acreditado a
 * sus liquidaciones sin el crédito que una persona rechazó, la diferencia (acreditado − esperado) y si cuadra.
 */
export interface TotalesContraEstadoDeCuenta {
  valorEsperado: Dinero;
  acreditado: Dinero;
  diferencia: Dinero;
  cuadra: boolean;
  /** Las sumas de los vales de todas las liquidaciones del corte, para la fila de totales (AP-287). */
  sumas: SumasDeLiquidacion;
}

/** `ResumenEstadoDeCuenta` (contrato 0.19.0-borrador; AP-226, AP-277, AP-286). */
export interface ResumenEstadoDeCuenta {
  propuestas: number;
  confirmadas: number;
  rechazadas: number;
  porCruzar: number;
  conDiferencia: number;
  colisiones: number;
  sinAcreditacion: number;
  pendientesLegitimos: number;
  confirmadasConDiferencia: number;
  semaforo: { verde: number; amarillo: number; rojo: number; gris: number };
  totales: TotalesContraEstadoDeCuenta;
  /** Los créditos del periodo que no son de ninguna liquidación del corte: van aparte del control. */
  creditosSinLiquidacion: { conteo: number; monto: Dinero };
  /** Hay estado de cuenta (AP-411) y ninguna liquidación espera una decisión: con el corte preparado, habilita la etapa 3 (0.20.0-borrador, AP-293). */
  bancoListo: boolean;
  /** Por cruzar, propuestas o con otro monto; varias acreditaciones no cuenta (AP-295). */
  liquidacionesPorDecidir: number;
  /** Las que se pueden confirmar en bloque: propuestas de un solo crédito con diferencia cero (0.28.0-borrador, AP-372). */
  porConfirmarExactos: number;
  /** Lo que se debía pagar de esas, igual a lo acreditado. */
  montoPorConfirmarExactos: Dinero;
}

/** 200 de POST /cortes/{id}/estado-cuenta/confirmar-exactos (OPA-087; contrato 0.28.0-borrador, AP-372). */
export interface ConfirmacionEnBloque {
  confirmados: number;
  /** Las que no entraron, con su motivo. */
  omitidos: { cruceId: number; motivo: string }[];
  resumen: ResumenEstadoDeCuenta;
}

/** Las sumas de los vales de una liquidación, sin los rechazados ni los anulados (contrato 0.19.0-borrador; AP-286). */
export interface SumasDeLiquidacion {
  vales: number;
  /** Comisión + valor a pagar del liquidador. */
  totalVale: Dinero;
  comision: Dinero;
  valorPago: Dinero;
  retencionIva: Dinero;
  retencionRenta: Dinero;
}

/** `MovimientoDeEstadoDeCuenta`: un crédito del estado de cuenta del banco receptor. */
export interface MovimientoDeEstadoDeCuenta {
  partidaId: number;
  fecha: string;
  monto: Dinero;
  concepto: string | null;
  documento: string | null;
  liquidacion5d: string | null;
}

export type ResultadoContraEstadoDeCuenta =
  | 'PROPUESTA'
  | 'CONFIRMADA'
  | 'CONFIRMADA_CON_DIFERENCIA'
  | 'RECHAZADA'
  | 'POR_CRUZAR'
  | 'CON_DIFERENCIA'
  | 'COLISION'
  | 'SIN_ACREDITACION'
  | 'PENDIENTE_LEGITIMO';

/** De dónde sale la fecha de pago de una liquidación (AP-285). */
export type OrigenFechaPago = 'ESTADO_DE_CUENTA' | 'LIQUIDADOR';

/** `LiquidacionContraEstadoDeCuenta`. */
export interface LiquidacionContraEstadoDeCuenta {
  liquidacionId: number;
  numeroLiquidacion: string | null;
  /** Los 5 últimos dígitos, los que el banco pone en el concepto del crédito. */
  numeroLiquidacion5d: string | null;
  fechaCorte: string | null;
  /** Las fechas del vale más antiguo y del más reciente de la liquidación, tal como constan en el archivo (AP-442). */
  valesDesde: string | null;
  valesHasta: string | null;
  valorEsperado: Dinero;
  acreditacion: MovimientoDeEstadoDeCuenta | null;
  /**
   * Sus créditos cuando son más de uno (0.21.0-borrador, AP-296): los posibles (`COLISION`), los del pago en varios
   * créditos o los descartados (`SIN_ACREDITACION` o `PENDIENTE_LEGITIMO`). Nulo si no: el único va en `acreditacion`.
   */
  creditos: CreditosDeLaLiquidacion | null;
  diferencia: Dinero | null;
  resultado: ResultadoContraEstadoDeCuenta;
  semaforo: SemaforoContraEstadoDeCuenta;
  cruceBancarioId: number | null;
  fechaPagoReal: string | null;
  /** La de la acreditación confirmada y, si no la hay, la del archivo del liquidador (AP-285). Solo informativa. */
  fechaPago: string | null;
  origenFechaPago: OrigenFechaPago | null;
  /** Lo que el banco debe depositar es `valorEsperado`: valor a pagar − retención de IVA − retención de renta. */
  sumas: SumasDeLiquidacion;
}

/** `CreditosDeLaLiquidacion` (0.21.0-borrador, AP-296): la suma y la diferencia las calcula el backend. */
export interface CreditosDeLaLiquidacion {
  movimientos: MovimientoDeEstadoDeCuenta[];
  suma: Dinero;
  /** La suma menos lo que se debía pagar. */
  diferencia: Dinero;
}

/** Qué decide una persona sobre una liquidación con varias acreditaciones posibles (OPA-085, AP-296). */
export type DecisionDeAcreditacion =
  | { decision: 'ELEGIR'; partidas: number[]; justificacion?: string }
  | { decision: 'NINGUNA'; motivo: string };

/** 200 de GET /cortes/{id}/estado-cuenta. */
export interface EstadoDeCuenta {
  resumen: ResumenEstadoDeCuenta;
  liquidaciones: LiquidacionContraEstadoDeCuenta[];
  creditosSinLiquidacion: MovimientoDeEstadoDeCuenta[];
}

/** 200 de GET /cortes/{id}/exportacion/opciones. */
export interface OpcionesDeExportacion {
  plantillas: { plantilla: string; lineas: number; total: Dinero }[];
  erroresPendientes: number;
  debilesPendientes: number;
}

/** 200 de POST /exportaciones/previsualizar: nada se guarda. */
export interface VistaPreviaDeExportacion {
  validaciones: { regla: string; ok: boolean; detalle: string; lineasInvalidas: { nroLinea: number; causa: string }[] }[];
  control: {
    banco: Dinero;
    cxc: Dinero;
    erroresMasSobrantes: Dinero;
    /** Lo que va de los vales a lo que lleva el archivo por las diferencias aceptadas con el importe de AX (AP-367). */
    diferenciasAceptadas: Dinero;
    cuadra: boolean;
  };
  preview: { plantilla: string; lineas: { nroLinea: number; campos: Record<string, string> }[] }[];
}

export type EstadoDeExportacion = 'GENERADA' | 'DEPOSITADA' | 'CONTABILIZADA' | 'FALLIDA' | 'ANULADA';

/** `Exportacion`: un archivo al ERP con su estado (EST-07). */
export interface Exportacion {
  id: number;
  grupoExport: string;
  corteId: number;
  plantilla: string;
  nombre: string;
  fechaContable: string;
  totalLineas: number;
  totalValor: Dinero;
  hash: string;
  estado: EstadoDeExportacion;
  generadaAt: string;
  numeroDocumentoErp: string | null;
  contabilizadoAt: string | null;
  errorDetalle: string | null;
}

export type TipoDeExportable = 'CONCILIADO_PERIODO' | 'ERRORES_NO_CRUZADOS';

/** `Exportable`: un Excel del periodo generado y archivado con su huella. */
export interface Exportable {
  id: number;
  tipo: TipoDeExportable;
  bancoId: number | null;
  periodo: string | null;
  corridaId: number | null;
  totalFilas: number;
  hash: string;
  generadoAt: string;
  generadoPor: string;
}

export type TipoDelHistorico = 'CORRIDA' | 'ARCHIVO' | 'DESCARGA_RPA' | 'EXPORTACION' | 'EXPORTABLE';

/** `ElementoDelHistorico` (SCR-016). */
export interface ElementoDelHistorico {
  tipo: TipoDelHistorico;
  id: number;
  bancoId: number | null;
  corteId: number | null;
  fecha: string;
  estado: string;
  resumen: string;
  depuradoAt: string | null;
}

/** Una acción que se audita, con su nombre (`getAuditoriaAcciones`, OPA-095; 0.40.0-borrador). */
export interface AccionDeAuditoria {
  codigo: string;
  descripcion: string;
}

/** `EventoDeAuditoria` (SCR-017). */
export interface EventoDeAuditoria {
  id: number;
  createdAt: string;
  usuario: string;
  bancoId: number | null;
  accion: string;
  accionDescripcion: string;
  tabla: string | null;
  registroId: number | null;
}

/** `DetalleDeEventoDeAuditoria`: lo que se guardó del evento. */
export interface DetalleDeEventoDeAuditoria extends EventoDeAuditoria {
  antes: unknown;
  despues: unknown;
  contexto: Record<string, string> | null;
}

/** `UsuarioNombre`. */
export interface UsuarioNombre {
  id: number;
  nombre: string;
}

/** `VersionDeReglas` (SCR-018). */
export interface VersionDeReglas {
  id: number;
  ambito: 'LIQUIDADOR' | 'COMUN';
  bancoId: number | null;
  packVersion: string;
  gitCommit: string;
  desplegadoAt: string;
  vigente: boolean;
}

/** `ParametroEfectivo`. */
export interface ParametroEfectivo {
  clave: string;
  valor: unknown;
  fuente: string | null;
  origen: 'PACK' | 'VERSION_PUBLICADA';
  versionId: number | null;
}

/** `ReglasDelLiquidador`: la versión con su configuración canónica. */
export interface ReglasDelLiquidador extends VersionDeReglas {
  config: { ambito: string; archivos: Record<string, unknown> };
  parametrosEfectivos: ParametroEfectivo[];
}

/** `DiferenciaDeReglas`. */
export interface DiferenciaDeReglas {
  archivo: string;
  ruta: string;
  cambio: 'AGREGADO' | 'QUITADO' | 'CAMBIADO';
  antes: unknown;
  despues: unknown;
}

/** El estado de un cruce propuesto (contrato 0.14.0-borrador, AP-264). */
export type EstadoDeCrucePropuesto = 'PROPUESTO' | 'CONFIRMADO' | 'RECHAZADO';

/**
 * Por lo que se piden los cruces: un estado, u `OBSERVADO`, los que el motor concilió solo aunque la autorización no
 * coincide (contrato 0.42.0-borrador, AP-542).
 */
export type FiltroDeCruces = EstadoDeCrucePropuesto | 'OBSERVADO';

/** `ValeDelCruce`: el vale del liquidador, como llegó en su archivo. */
export interface ValeDelCruce {
  transaccionId: number;
  liquidacion: string | null;
  lote: string | null;
  voucher: string | null;
  autorizacion: string | null;
  fecha: string;
  valor: Dinero;
}

/** `CuentaPorCobrarDelCruce`: la cuenta por cobrar del reporte, con sus llaves como están en el ERP. */
export interface CuentaPorCobrarDelCruce {
  partidaId: number;
  lote: string | null;
  voucher: string | null;
  autorizacion: string | null;
  fecha: string | null;
  valor: Dinero;
  asiento: string | null;
  perfil: string | null;
}

/** `CrucePropuesto`: un cruce entre un vale y una cuenta por cobrar que espera a una persona, o que ya resolvió. */
export interface CrucePropuesto {
  matchId: number;
  estado: EstadoDeCrucePropuesto;
  regla: string;
  vale: ValeDelCruce;
  cuentaPorCobrar: CuentaPorCobrarDelCruce;
  /** Los datos del vale que no coinciden con los de la cuenta por cobrar: `autorizacion` o `fecha`. */
  noCoinciden: string[];
  candidatasAlternas: number;
  /** Si se propone por ser la única cuenta por cobrar con el importe del vale (AP-266; contrato 0.24.0-borrador). */
  porImporte: boolean;
  /** Las otras cuentas por cobrar de la carga con el lote y el voucher del vale, sin la del cruce; hasta 10 (AP-312). */
  otrasDelLoteYVoucher: CuentaPorCobrarDelRastro[];
  /** Por qué se mira un cruce que el motor concilió solo; nulo en los demás (AP-542). */
  observacion: string | null;
}

/** `CandidataDeCruce`: una cuenta por cobrar que se puede cruzar con el vale de una propuesta. */
export interface CandidataDeCruce {
  cuentaPorCobrar: CuentaPorCobrarDelCruce;
  propuesta: boolean;
  noCoinciden: string[];
}

/** 200 de POST /matches/{id}/confirmar. */
export interface CruceConfirmado {
  estado: string;
  confirmadoPor: string;
  confirmadoAt: string;
}

/** 200 de POST /matches/confirmar-lote: cada cruce se confirma o se rechaza por separado. */
export interface ResultadoDeConfirmarCruces {
  confirmados: { matchId: number; estado: string }[];
  rechazados: { matchId: number; quePaso: string; porQue: string }[];
}

/** Un archivo recibido, como lo nombra el rastro de un error (contrato 0.15.0-borrador, AP-276). */
export interface ArchivoDelRastro {
  archivoId: number;
  nombre: string;
  recibidoAt: string;
  origen: string;
}

/** Una cuenta por cobrar del rastro: candidata o parecida, con lo que no coincide con el vale. */
export interface CuentaPorCobrarDelRastro {
  partidaId: number;
  asiento: string | null;
  lote: string | null;
  voucher: string | null;
  autorizacion: string | null;
  fecha: string | null;
  valor: Dinero;
  perfil: string | null;
  noCoinciden: string[];
  cruzadaConOtroVale: boolean;
}

/** `ComparacionConAx`: el vale de un error sin registro y las cuentas por cobrar de su causa (AP-405). */
export interface ComparacionConAx {
  causa: CausaDeError;
  vale: {
    lote: string | null;
    voucher: string | null;
    autorizacion: string | null;
    fecha: string | null;
    valor: Dinero;
  };
  cuentas: CuentaPorCobrarDelRastro[];
}

/** `RastroDeError`: de dónde viene el vale de un error, qué buscó el motor, qué encontró y su historia (OPA-081). */
export interface RastroDeError {
  error: {
    errorId: number;
    estado: string;
    motivo: string;
    etiqueta: string;
    quePaso: string | null;
    queHacer: string | null;
    abiertoAt: string;
    corridaId: number | null;
    intentosReproceso: number;
  };
  origen: {
    transaccionId: number;
    archivo: ArchivoDelRastro;
    entrega: ArchivoDelRastro | null;
    fila: number | null;
    liquidacion: string | null;
    recibido: { columna: string; campo: string | null; valor: string | null }[];
  };
  busqueda: {
    corridaId: number | null;
    packVersion: string | null;
    reporteAx: ArchivoDelRastro | null;
    niveles: { nivel: string; llaves: string[]; conConfirmacion: boolean }[];
  };
  /** El vale junto a las cuentas por cobrar que explican su causa; nula si no hay ninguna (AP-405). */
  comparacion: ComparacionConAx | null;
  candidatas: CuentaPorCobrarDelRastro[];
  parecidas: CuentaPorCobrarDelRastro[];
  historia: { fecha: string; quien: string | null; accion: string; detalle: string | null }[];
}

/** `CambioDelVale`: un campo que cambió al normalizar el vale o al reclasificarlo (contrato 0.22.0-borrador). */
export interface CambioDelVale {
  campo: string;
  original: string | null;
  /** Nulo si el campo no se guarda como dato del vale. */
  transformado: string | null;
}

/** `CruceDelVale`: el cruce vivo del vale con una cuenta por cobrar. */
export interface CruceDelVale {
  matchId: number;
  tipo: 'EXACTO' | 'DEBIL' | 'MANUAL';
  estado: 'PROPUESTO' | 'CONFIRMADO';
  regla: string;
  corridaId: number | null;
  cuentaPorCobrar: CuentaPorCobrarDelCruce;
  diferenciaValor: Dinero;
  confirmadoPor: string | null;
  confirmadoAt: string | null;
  /**
   * Los datos que exigía la regla del cruce, en el orden del pack: `lote`, `voucher`, `autorizacion`, `fecha` o `valor`.
   * Vacío en un cruce manual o si la regla ya no está en el pack del vale (contrato 0.23.0-borrador, AP-306).
   */
  llaves: string[];
  /** Los datos del vale que no coinciden con los de la cuenta por cobrar, comparados normalizados (AP-306). */
  noCoinciden: string[];
  /** Por qué se mira un cruce que el motor concilió solo; nulo en los demás (AP-542). */
  observacion: string | null;
}

/** `CalculoDelVale`: un cálculo vigente; la tasa es nula si el valor viene en el archivo. */
export interface CalculoDelVale {
  concepto: 'COMISION' | 'IVA' | 'RENTA' | 'FINANCIAMIENTO_EXCLUIDO' | 'AJUSTE_CENTAVOS';
  base: Dinero;
  tasa: string | null;
  valor: Dinero;
  regla: string;
  corridaId: number;
  packVersion: string;
}

/** `DetalleDeVoucher`: contra qué cruzó un vale, con qué regla y qué le pasó (OPA-086; contrato 0.22.0-borrador). */
export interface DetalleDeVoucher {
  vale: {
    transaccionId: number;
    corteId: number;
    bancoId: number;
    liquidacion: string | null;
    lote: string | null;
    voucher: string | null;
    autorizacion: string | null;
    marca: string | null;
    fecha: string;
    valor: Dinero;
    estado: string;
    esRechazo: boolean;
  };
  origen: RastroDeError['origen'];
  cambios: CambioDelVale[];
  cruce: CruceDelVale | null;
  calculos: CalculoDelVale[];
  error: { errorId: number; estado: string; motivo: string; etiqueta: string } | null;
  sobrante: { sobranteId: number; estado: string; valor: Dinero } | null;
  documentoDelErp: string | null;
  historia: RastroDeError['historia'];
}

/** `FilasObservadas`: las filas de un archivo que la lectura dejó observadas o apartadas (contrato 0.16.0-borrador, OPA-082). */
export interface FilasObservadas {
  archivoId: number;
  nombre: string;
  estado: string;
  motivoDelRechazo: string | null;
  /** Cuántas hay; `filas` trae como máximo 500. */
  total: number;
  filas: {
    fila: number;
    tipo: 'OBSERVADA' | 'APARTADA';
    motivo: string;
    contenido: { columna: string; valor: string | null }[];
  }[];
}
