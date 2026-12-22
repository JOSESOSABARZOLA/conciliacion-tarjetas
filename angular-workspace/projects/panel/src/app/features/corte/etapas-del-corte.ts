import { CorridaResumen, CorteDetalle } from '../../core/api/contrato';
import { EstadoDePaso } from '../../shared/pasos/pasos';

/**
 * Lo que hace el botón principal del paso actual (AP-325). El cierre en sí no está definido: en la etapa 4 el botón lleva
 * al primer pendiente de la lista (F3, AP-454).
 */
export type AccionDeLaEtapa = 'PREPARAR' | 'ESTADO_DE_CUENTA' | 'CONCILIAR' | 'LO_QUE_FALTA';

/** Una de las cuatro etapas del corte: las tres corridas de AP-293 y el cierre. */
interface Etapa {
  /** Su nombre en la franja. */
  titulo: string;
  /** Su nombre en el panel del paso actual. */
  tituloDelPaso: string;
  /** Lo que dice cuando es la siguiente de la actual o una posterior. */
  seHabilita: string;
  accion: AccionDeLaEtapa;
}

export const ETAPAS_DEL_CORTE: readonly Etapa[] = [
  { titulo: 'Preparar', tituloDelPaso: 'Preparar el corte', seHabilita: '', accion: 'PREPARAR' },
  {
    titulo: 'Decidir con el banco',
    tituloDelPaso: 'Decidir con el banco',
    seHabilita: 'Se habilita al preparar',
    accion: 'ESTADO_DE_CUENTA',
  },
  {
    titulo: 'Conciliar con las cuentas por cobrar',
    tituloDelPaso: 'Conciliar con las cuentas por cobrar',
    seHabilita: 'Se habilita al decidir con el banco',
    accion: 'CONCILIAR',
  },
  {
    titulo: 'Cerrar el corte',
    tituloDelPaso: 'Cerrar el corte',
    seHabilita: 'Se habilita al conciliar',
    accion: 'LO_QUE_FALTA',
  },
];

/** El paso actual: su número (de 1 a 4), sus títulos, qué hace y su acción. */
export interface PasoActual extends Etapa {
  numero: number;
  explicacion: string;
}

type DatosDeLasEtapas = Pick<CorteDetalle, 'estado' | 'etapas'>;

/**
 * El estado de cada etapa, de los indicadores del backend: no es una cifra, es cómo se presentan (AP-325). La actual
 * es la primera que no está lista; las anteriores están listas y las siguientes, bloqueadas. Un corte cerrado las
 * tiene todas listas.
 */
export function estadosDeLasEtapas({ estado, etapas }: DatosDeLasEtapas): EstadoDePaso[] {
  if (estado === 'CERRADO') {
    return ETAPAS_DEL_CORTE.map(() => 'hecho');
  }
  const actual = indiceDeLaActual(etapas);
  return ETAPAS_DEL_CORTE.map((_, indice) => (indice < actual ? 'hecho' : indice === actual ? 'en-curso' : 'bloqueado'));
}

/** El paso actual con lo que hace, o nulo si el corte está cerrado. */
export function pasoActual({ estado, etapas }: DatosDeLasEtapas): PasoActual | null {
  if (estado === 'CERRADO') {
    return null;
  }
  const indice = indiceDeLaActual(etapas);
  return { ...ETAPAS_DEL_CORTE[indice], numero: indice + 1, explicacion: explicacion(indice, etapas) };
}

function indiceDeLaActual({ preparada, bancoListo, conciliada }: CorteDetalle['etapas']): number {
  if (!preparada) {
    return 0;
  }
  if (!bancoListo) {
    return 1;
  }
  return conciliada ? 3 : 2;
}

function explicacion(indice: number, { liquidacionesPorDecidir }: CorteDetalle['etapas']): string {
  switch (indice) {
    case 0:
      return 'Lee los vales de las liquidaciones recibidas, separa los rechazados por el liquidador y calcula comisiones y retenciones. No contabiliza nada.';
    case 1:
      return pendienteDelBanco(liquidacionesPorDecidir);
    case 2:
      return 'Cruza con el reporte de cuentas por cobrar del ERP los vales que el banco ya pagó. Los cruces exactos se concilian solos; los débiles esperan a que una persona los confirme.';
    default:
      return 'Lo pendiente va primero, en el orden en que se resuelve: el banco, los errores y los cruces.';
  }
}

/**
 * Lo que le falta a la etapa 2 cuando el backend dice que el banco no está listo. Sin ninguna liquidación por decidir,
 * lo que falta es el estado de cuenta: no hay con qué decidir (AP-411).
 */
export function pendienteDelBanco(liquidacionesPorDecidir: number): string {
  switch (liquidacionesPorDecidir) {
    case 0:
      return 'Falta cargar el estado de cuenta: ninguno trae créditos en las fechas del corte.';
    case 1:
      return 'Falta por decidir 1 liquidación frente al estado de cuenta.';
    default:
      return `Faltan por decidir ${liquidacionesPorDecidir} liquidaciones frente al estado de cuenta.`;
  }
}

/** Cómo se nombra cada tipo de corrida en la pantalla (AP-293: la preparación es la etapa 1). */
export const NOMBRE_DEL_TIPO: Record<
  CorridaResumen['tipo'],
  { historial: string; enCurso: string; fallo: string; terminada: string }
> = {
  PREPARACION: { historial: 'Preparación', enCurso: 'Preparación en curso', fallo: 'La última preparación falló', terminada: 'Preparación terminada' },
  CONCILIACION: { historial: 'Conciliación', enCurso: 'Conciliación en curso', fallo: 'La última conciliación falló', terminada: 'Conciliación terminada' },
  REPROCESO_ERRORES: { historial: 'Reproceso', enCurso: 'Reproceso en curso', fallo: 'El último reproceso falló', terminada: 'Reproceso terminado' },
};
