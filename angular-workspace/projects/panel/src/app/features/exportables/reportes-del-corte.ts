import { CorridaResumen, CorteDetalle } from '../../core/api/contrato';
import { FaltaParaLaPlantilla } from '../estado-cuenta/falta-para-la-plantilla';

export type ClaveDeReporte =
  | 'reporte'
  | 'rechazados'
  | 'pendientes'
  | 'procesados'
  | 'asiento'
  | 'plantilla'
  | 'libro'
  | 'resumen'
  | 'conciliado'
  | 'errores';

/** Por qué un reporte todavía no se puede bajar, con la pantalla del corte donde se resuelve. */
export interface MotivoDeEspera {
  texto: string;
  enlace: string;
  /** Dentro de `cortes/:corteId`; vacía, en «General». */
  pantalla: '' | 'cruces' | 'estado-cuenta';
}

export interface Reporte {
  clave: ClaveDeReporte;
  nombre: string;
  /** Qué trae el Excel, según el contrato y el código que lo arma. */
  trae: string;
  espera: MotivoDeEspera | null;
}

export interface GrupoDeReportes {
  clave: 'banco' | 'erp' | 'control';
  titulo: string;
  para: string;
  reportes: Reporte[];
}

/** La plantilla mientras no se sabe si se puede: el estado de cuenta se está leyendo o no se pudo leer. */
export type EstadoDeLaPlantilla = FaltaParaLaPlantilla | { que: 'LEYENDO' } | { que: 'SIN_LEER' };

/** La última corrida completada: la del resumen que se descarga. */
export function ultimaCompletada(corte: CorteDetalle): CorridaResumen | undefined {
  return corte.corridas.find((corrida) => corrida.estado === 'COMPLETADA');
}

/**
 * Lo que falta para los archivos de lo conciliado y lo rechazado (AP-401, AP-492, AP-494): la última corrida del corte
 * es una conciliación terminada bien y no quedan cruces propuestos, porque lo que se rechace va en ellos.
 */
function esperaDeLaConciliacion(corte: CorteDetalle): MotivoDeEspera | null {
  if (corte.corridas.some((corrida) => corrida.estado === 'EN_EJECUCION')) {
    return { texto: 'Hay una corrida en curso: espere a que termine', enlace: 'Ver el avance', pantalla: '' };
  }
  if (!corte.etapas.conciliada) {
    return { texto: 'Falta conciliar con las cuentas por cobrar', enlace: 'Ir a General', pantalla: '' };
  }
  if (corte.corridas[0]?.estado !== 'COMPLETADA') {
    return { texto: 'La última corrida falló', enlace: 'Ir a General', pantalla: '' };
  }
  const cruces = corte.checklistCierre.debilesPendientes;
  if (cruces > 0) {
    return { texto: `Falta decidir ${cruces} ${cruces === 1 ? 'cruce' : 'cruces'}`, enlace: 'Revisar los cruces', pantalla: 'cruces' };
  }
  return null;
}

function esperaDeLaPlantilla(estado: EstadoDeLaPlantilla): MotivoDeEspera | null {
  const enElEstadoDeCuenta = (texto: string): MotivoDeEspera => ({ texto, enlace: 'Ir a Estado de cuenta', pantalla: 'estado-cuenta' });
  switch (estado?.que) {
    case 'LEYENDO':
      return enElEstadoDeCuenta('Comprobando el estado de cuenta…');
    case 'SIN_LEER':
      return enElEstadoDeCuenta('No se pudo comprobar el estado de cuenta');
    case 'ESTADO_DE_CUENTA':
      return enElEstadoDeCuenta('Falta cargar y decidir el estado de cuenta');
    case 'DECIDIR':
      return enElEstadoDeCuenta(`Falta decidir ${estado.cuantas} ${estado.cuantas === 1 ? 'liquidación' : 'liquidaciones'}`);
    case 'PAGO':
      return enElEstadoDeCuenta('El banco todavía no pagó ninguna liquidación');
    default:
      return null;
  }
}

/**
 * Los reportes del corte por quién los usa (N13 y N14). Los que el rol no puede bajar no salen: el servidor solo da los
 * dos primeros grupos a quien opera. «Vales sin conciliar» no va con lo que se envía al liquidador: trae datos del ERP.
 */
export function gruposDeReportes(corte: CorteDetalle, opera: boolean, plantilla: EstadoDeLaPlantilla): GrupoDeReportes[] {
  const conciliacion = esperaDeLaConciliacion(corte);
  const completada = ultimaCompletada(corte);
  const deQuienOpera: GrupoDeReportes[] = [
    {
      clave: 'banco',
      titulo: 'Para el liquidador',
      para: 'Lo que se le envía.',
      reportes: [
        {
          clave: 'reporte',
          nombre: 'Reporte para el liquidador',
          trae: 'Sus vales rechazados con la causal, las filas observadas o apartadas, sus archivos rechazados y las liquidaciones cuya acreditación no cuadra o no llegó.',
          espera: null,
        },
      ],
    },
    {
      clave: 'erp',
      titulo: 'Para el ERP y contabilidad',
      para: 'De uso interno: no los envíe al liquidador.',
      reportes: [
        {
          clave: 'rechazados',
          nombre: 'Vales sin conciliar',
          trae: 'Cada vale que no se concilió, con su causa y lo parecido que hay en el ERP.',
          espera: conciliacion,
        },
        {
          clave: 'pendientes',
          nombre: 'Funciones AX: con error',
          trae: 'Cada cuenta por cobrar sin conciliar, con su causa y su antigüedad.',
          espera: conciliacion,
        },
        {
          clave: 'procesados',
          nombre: 'Funciones AX: procesados',
          trae: 'Cada cuenta por cobrar conciliada, con el vale con que se cruzó.',
          espera: conciliacion,
        },
        {
          clave: 'asiento',
          nombre: 'Asiento de cobro',
          trae: 'Los pagos confirmados del estado de cuenta y la comisión, contra los vales que pagó el banco.',
          espera: conciliacion,
        },
        {
          clave: 'plantilla',
          nombre: 'Plantilla de apoyo',
          trae: 'Los vales de las liquidaciones pagadas, con la fecha de pago del estado de cuenta.',
          espera: esperaDeLaPlantilla(plantilla),
        },
      ],
    },
  ];
  return [
    ...(opera ? deQuienOpera : []),
    {
      clave: 'control',
      titulo: 'Para el control del corte',
      para: 'Lo que respalda el cierre.',
      reportes: [
        {
          clave: 'libro',
          nombre: 'Libro de cuadre',
          trae: 'Los vales, las liquidaciones y los créditos del banco, y cómo se calcula cada cifra.',
          espera: null,
        },
        {
          clave: 'resumen',
          nombre: completada ? `Resumen de la corrida ${completada.id}` : 'Resumen de la corrida',
          trae: 'La ecuación de control, el desglose, los avisos y los archivos que usó.',
          espera: completada ? null : { texto: 'Todavía no hay una corrida completada', enlace: 'Ir a General', pantalla: '' },
        },
        {
          clave: 'conciliado',
          nombre: 'Lo conciliado',
          trae: 'Los vales conciliados, con su asiento y su documento del ERP. Queda archivado.',
          espera: null,
        },
        {
          clave: 'errores',
          nombre: 'Los errores',
          trae: 'Los errores abiertos y tratados, con su motivo y qué hacer. Queda archivado.',
          espera: null,
        },
      ],
    },
  ];
}
