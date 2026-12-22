import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Corrida, CorridaResumen, MontosDeCorrida } from '../../core/api/contrato';
import {
  BarraDeComposicion,
  SegmentoDeComposicion,
  TonoDeSegmento,
} from '../../shared/barra-de-composicion/barra-de-composicion';
import { RouterLink } from '@angular/router';
import { Alerta } from '../../shared/alerta/alerta';
import { CifraDelControl, Control } from '../../shared/control/control';
import { estadoLegible } from '../../shared/estado/catalogo-de-estados';
import { formatearImporte } from '../../shared/formato/formatos';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { NOMBRE_DEL_TIPO } from './etapas-del-corte';

type Clave = keyof MontosDeCorrida;

/** El nombre de un término: el del estado del vale que cuenta (EST-02), del catálogo, como en la lista de vales (F12). */
const delVale = (codigo: string): string => estadoLegible('voucher', codigo).etiqueta;

/** No son vales: líneas del archivo que se guardan, pero no suman (VF-08). */
const EXCLUIDOS = 'Registros excluidos';

/**
 * Los términos de la ecuación de control, en el orden en que se muestran, con el color de su segmento y el estado del
 * vale que cuentan (EST-02), para llevar a sus vales; los excluidos no son vales y no llevan a ninguna lista.
 */
const TERMINOS: readonly (readonly [Clave, string, TonoDeSegmento, string | null])[] = [
  ['conciliadas', delVale('CONCILIADA'), 'exito', 'CONCILIADA'],
  ['pendientesLegitimas', delVale('PENDIENTE_LEGITIMA'), 'neutro', 'PENDIENTE_LEGITIMA'],
  ['esperandoBanco', delVale('NORMALIZADA'), 'informacion', 'NORMALIZADA'],
  ['propuestasDebiles', delVale('PROPUESTA_DEBIL'), 'advertencia', 'PROPUESTA_DEBIL'],
  ['erroresAbiertos', delVale('NO_CUADRADA'), 'peligro', 'NO_CUADRADA'],
  ['sobrantes', delVale('SOBRANTE'), 'advertencia', 'SOBRANTE'],
  ['excluidos', EXCLUIDOS, 'neutro', null],
  ['rechazadas', delVale('RECHAZADA'), 'neutro', 'RECHAZADA'],
];

/**
 * Qué quiere decir cada término que no se explica solo, en una frase (F24). De su fuente: el glosario (DEC-001), el
 * contrato (`esperandoBanco`, AP-293) y VF-08 (excluidos). Ninguna regla nueva.
 */
const DEFINICIONES: readonly { termino: string; que: string }[] = [
  {
    termino: delVale('PENDIENTE_LEGITIMA'),
    que: 'No cruza por una razón conocida, por ejemplo el corte de fin de mes. No es un error.',
  },
  {
    termino: delVale('NORMALIZADA'),
    que: 'El banco aún no pagó su liquidación: no se cruza con las cuentas por cobrar hasta que se confirme el pago.',
  },
  {
    termino: delVale('PROPUESTA_DEBIL'),
    que: 'Un cruce débil: coincide solo por algunas llaves, y una persona debe confirmarlo.',
  },
  {
    termino: EXCLUIDOS,
    que: 'Líneas del archivo que no son vales, como las cabeceras y los totales: se guardan, pero no suman.',
  },
];

function vales(conteo: number): string {
  return conteo === 1 ? '1 vale' : `${conteo} vales`;
}

/** «a, b y c»: los nombres de los términos sin vales, para decirlos en una frase. */
function enUnaFrase(nombres: string[]): string {
  return nombres.length < 2 ? nombres.join('') : `${nombres.slice(0, -1).join(', ')} y ${nombres[nombres.length - 1]}`;
}

/**
 * La composición del corte tras una corrida terminada (AP-240; rediseño, plan §7). Arriba, la ecuación de control
 * (UXC-25): lo declarado y la diferencia en su celda, con el veredicto del backend, también cuando cuadra (F5 de la
 * crítica del UX-07, AP-454). Debajo, cada término con su número de vales y su importe en `conc-barra-de-composicion`.
 * Solo se listan los términos con vales; los demás se nombran en una frase. Nada se suma: el total y la diferencia son
 * los del backend.
 */
@Component({
  selector: 'conc-balance-de-la-corrida',
  imports: [Alerta, BarraDeComposicion, Control, FechaHoraPipe, RouterLink],
  templateUrl: './balance-de-la-corrida.html',
  styleUrl: './balance-de-la-corrida.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BalanceDeLaCorrida {
  readonly corrida = input.required<Corrida>();
  /** Si el corte aún tiene pendientes para cerrar: que la ecuación cuadre no lo deja listo (F5). */
  readonly quedanPendientes = input(false);
  /** El corte, para que cada término lleve a sus vales en la pestaña Vales (F11). Sin él, los términos no enlazan. */
  readonly corteId = input<number | null>(null);
  /** Si es una corrida anterior, elegida en el historial: se dice, con la vuelta a la última (F14). */
  readonly anterior = input(false);
  /** Con el corte cerrado, estas cifras son las de la corrida y no una foto del cierre: se dice (F9). */
  readonly cerrado = input(false);
  protected readonly definiciones = DEFINICIONES;

  /** El balance de una preparación es el de la etapa 1; el de las demás, el de la conciliación (AP-293). */
  protected readonly titulo = computed(() =>
    this.corrida().tipo === 'PREPARACION' ? 'Composición tras la preparación' : 'Composición del corte',
  );
  /**
   * De qué corrida son las cifras: la composición es la de la última completada, que puede ser un reproceso, y no cambia
   * con lo que se resuelve después (F4 de la crítica del UX-07, AP-454).
   */
  protected readonly deLaCorrida = computed(() => {
    const { id, tipo } = this.corrida();
    return `Corrida ${id} · ${NOMBRE_DEL_TIPO[tipo as CorridaResumen['tipo']]?.historial ?? tipo}`;
  });

  /** Lo declarado y la diferencia, como los da el backend; la diferencia se destaca si no cuadra. */
  protected readonly cifras = computed<CifraDelControl[]>(() => {
    const resultados = this.corrida().resultados;
    if (resultados === null) {
      return [];
    }
    const { totalRegistros, totalMonto, diferencia, ecuacionOk } = resultados;
    return [
      { etiqueta: 'Declarado por el liquidador', valor: formatearImporte(totalMonto), detalle: vales(totalRegistros) },
      {
        etiqueta: 'Diferencia contra lo declarado',
        valor: formatearImporte(diferencia.monto),
        detalle: vales(diferencia.conteo),
        destacada: !ecuacionOk,
      },
    ];
  });

  private readonly terminos = computed<SegmentoDeComposicion[]>(() => {
    const { resultados, montos } = this.corrida();
    if (resultados === null || montos === null) {
      return [];
    }
    const corteId = this.corteId();
    // Lleva a los vales que hoy están en ese estado: la cifra es la de la corrida y la lista, la de ahora
    return TERMINOS.map(([clave, texto, tono, estado]) => ({
      texto,
      conteo: resultados[clave],
      monto: montos[clave],
      tono,
      enlace:
        corteId === null || estado === null
          ? null
          : { ruta: ['/cortes', corteId, 'vales'], parametros: { estado }, queLleva: 'ver los vales que hoy están así' },
    }));
  });
  protected readonly conVales = computed(() => this.terminos().filter((termino) => termino.conteo > 0));
  protected readonly sinVales = computed(() =>
    enUnaFrase(
      this.terminos()
        .filter((termino) => termino.conteo === 0)
        .map((termino) => termino.texto.toLocaleLowerCase('es-EC')),
    ),
  );
}
