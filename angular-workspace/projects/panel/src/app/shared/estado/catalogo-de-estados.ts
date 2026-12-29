import { NombreDeIcono } from '../icono/icono';

/** El papel de un estado: decide su color, que nunca va solo (UI_DESIGN_GUIDELINES §2; RNF-070). */
export type RolDeEstado = 'exito' | 'advertencia' | 'peligro' | 'informacion' | 'neutro';

/** De qué es el estado: el mismo código significa cosas distintas en cada dominio. */
export type DominioDeEstado =
  | 'archivo'
  | 'corrida'
  | 'corte'
  | 'voucher'
  | 'error'
  | 'sobrante'
  | 'exportacion'
  | 'exportable'
  | 'estado-cuenta'
  | 'cruce'
  | 'descarga'
  | 'semaforo'
  | 'semaforo-estado-cuenta';

export interface EstadoLegible {
  etiqueta: string;
  /** La de una tabla, si la completa no cabe en su columna (M05); la completa va en el detalle. */
  etiquetaCorta?: string;
  rol: RolDeEstado;
  icono: NombreDeIcono;
}

const e = (etiqueta: string, rol: RolDeEstado, icono: NombreDeIcono): EstadoLegible => ({ etiqueta, rol, icono });

/**
 * El único catálogo de estados del panel (CUI-22): los códigos del contrato, en español y con su papel y su icono
 * (UI_DESIGN_GUIDELINES §6). Una pantalla no traduce estados por su cuenta.
 */
const CATALOGO: Record<DominioDeEstado, Record<string, EstadoLegible>> = {
  archivo: {
    RECIBIDO: e('Recibido', 'informacion', 'reloj'),
    VALIDADO: e('Validado', 'exito', 'verificacion'),
    RECHAZADO: e('Rechazado', 'peligro', 'cruz'),
    PROCESANDO: e('En proceso', 'informacion', 'progreso'),
    PROCESADO: e('Procesado', 'exito', 'verificacion'),
    ERROR_PROCESO: e('Falló el proceso', 'peligro', 'cruz'),
    ANULADO: e('Anulado', 'neutro', 'cruz'),
    DUPLICADO: e('Repetido', 'advertencia', 'exclamacion'),
  },
  corrida: {
    EN_EJECUCION: e('En proceso', 'informacion', 'progreso'),
    COMPLETADA: e('Completada', 'exito', 'verificacion'),
    FALLIDA: e('Falló', 'peligro', 'cruz'),
    CANCELADA: e('Cancelada', 'neutro', 'cruz'),
    ANULADA: e('Anulada', 'neutro', 'cruz'),
  },
  corte: {
    ABIERTO: e('Abierto', 'informacion', 'reloj'),
    CONCILIADO_BANCO: e('Conciliado con el banco', 'exito', 'verificacion'),
    CERRADO: e('Cerrado', 'neutro', 'candado'),
  },
  voucher: {
    // Un vale que sigue normalizado espera al banco (EST-02, AP-293): el mismo nombre que su término en la composición
    // y en la lista del cierre (F12 de la segunda crítica del UX-07)
    NORMALIZADA: e('Esperando al banco', 'informacion', 'reloj'),
    PROPUESTA_DEBIL: e('Por confirmar', 'advertencia', 'interrogacion'),
    NO_CUADRADA: e('Con error', 'peligro', 'exclamacion'),
    PENDIENTE_LEGITIMA: e('Pendiente legítimo', 'informacion', 'reloj'),
    CONCILIADA: e('Conciliado', 'exito', 'verificacion'),
    SOBRANTE: e('Sobrante', 'advertencia', 'mas'),
    EXPORTADA: e('Exportado', 'informacion', 'flecha'),
    CONTABILIZADA: e('Contabilizado', 'exito', 'documento-verificado'),
    RECHAZADA: e('Rechazado por el liquidador', 'neutro', 'cruz'),
    ANULADA: e('Anulado', 'neutro', 'cruz'),
  },
  error: {
    ABIERTO: e('Abierto', 'peligro', 'exclamacion'),
    EN_INVESTIGACION: e('En investigación', 'advertencia', 'interrogacion'),
    EN_REPROCESO: e('En reproceso', 'informacion', 'progreso'),
    RESUELTO_MATCH: e('Resuelto: conciliado', 'exito', 'verificacion'),
    RESUELTO_SOBRANTE: e('Resuelto: sobrante', 'exito', 'mas'),
    DESCARTADO: e('Descartado', 'neutro', 'cruz'),
  },
  sobrante: {
    REGISTRADO: e('Registrado', 'advertencia', 'mas'),
    EXPORTADO: e('Exportado', 'informacion', 'flecha'),
    CONTABILIZADO: e('Contabilizado', 'exito', 'documento-verificado'),
    RECLAMADO: e('Reclamado', 'informacion', 'flecha'),
    DEVUELTO: e('Devuelto', 'neutro', 'flecha'),
    // Un sobrante solo se anula al devolverlo a errores (AP-225)
    ANULADO: e('Anulado (devuelto a errores)', 'neutro', 'cruz'),
  },
  exportacion: {
    GENERADA: e('Generado', 'informacion', 'documento'),
    DEPOSITADA: e('Entregado al ERP', 'informacion', 'flecha'),
    CONTABILIZADA: e('Contabilizado', 'exito', 'documento-verificado'),
    FALLIDA: e('Rechazado por el ERP', 'peligro', 'cruz'),
    ANULADA: e('Anulado', 'neutro', 'cruz'),
  },
  exportable: {
    GENERADO: e('Generado', 'informacion', 'documento'),
  },
  'estado-cuenta': {
    PROPUESTA: e('Por confirmar', 'advertencia', 'interrogacion'),
    CONFIRMADA: e('Conciliada con el banco', 'exito', 'verificacion'),
    CONFIRMADA_CON_DIFERENCIA: e('Conciliada con diferencia', 'exito', 'verificacion'),
    RECHAZADA: e('Cruce rechazado', 'neutro', 'cruz'),
    POR_CRUZAR: e('Por cruzar', 'informacion', 'reloj'),
    CON_DIFERENCIA: e('Acreditación con otro monto', 'advertencia', 'exclamacion'),
    COLISION: e('Varias acreditaciones posibles', 'advertencia', 'exclamacion'),
    // El mismo nombre que su grupo del semáforo (F8 del cierre)
    SIN_ACREDITACION: e('Falta el pago', 'peligro', 'exclamacion'),
    PENDIENTE_LEGITIMO: {
      ...e('Pendiente legítimo: se paga el mes siguiente', 'neutro', 'reloj'),
      etiquetaCorta: 'Se paga el mes siguiente',
    },
  },
  cruce: {
    PROPUESTO: e('Por confirmar', 'advertencia', 'interrogacion'),
    CONFIRMADO: e('Confirmado por una persona', 'exito', 'verificacion'),
    // Del panel, no del contrato: un cruce exacto que no confirmó nadie (UXI-10)
    CONFIRMADO_POR_EL_MOTOR: e('Confirmado por el motor', 'exito', 'verificacion'),
    RECHAZADO: e('Rechazado', 'neutro', 'cruz'),
  },
  descarga: {
    EN_CURSO: e('En proceso', 'informacion', 'progreso'),
    OK: e('Descargado', 'exito', 'verificacion'),
    FALLIDA: e('Falló', 'peligro', 'cruz'),
    SIN_DATOS: e('Sin datos', 'advertencia', 'exclamacion'),
  },
  // Mientras el semáforo sea provisional y no mida plazos (Q-32), sus etiquetas no hablan de plazos
  semaforo: {
    VERDE: e('Al día', 'exito', 'verificacion'),
    AMARILLO: e('Con pendientes', 'advertencia', 'reloj'),
    ROJO: e('Requiere atención', 'peligro', 'exclamacion'),
  },
  // Tolerancia cero (AP-277): el color dice qué necesita la liquidación, no si el importe es grande
  'semaforo-estado-cuenta': {
    VERDE: e('Cuadra', 'exito', 'verificacion'),
    AMARILLO: e('Decidir', 'advertencia', 'interrogacion'),
    ROJO: e('Falta el pago', 'peligro', 'exclamacion'),
    GRIS: e('Se paga el mes siguiente', 'neutro', 'reloj'),
  },
};

/** Los estados de un dominio, en el orden del catálogo, para un filtro (plan de la iteración 2, 1.14). */
export function estadosDelDominio(dominio: DominioDeEstado): { codigo: string; nombre: string }[] {
  return Object.entries(CATALOGO[dominio]).map(([codigo, estado]) => ({ codigo, nombre: estado.etiqueta }));
}

/** Un código que el catálogo no conoce se muestra tal cual, sin papel: mejor visible que oculto. */
export function estadoLegible(dominio: DominioDeEstado, codigo: string): EstadoLegible {
  return CATALOGO[dominio][codigo] ?? e(codigo, 'neutro', 'punto');
}
