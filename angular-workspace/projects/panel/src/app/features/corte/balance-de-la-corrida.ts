import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Corrida, CorridaResumen, MontosDeCorrida } from '../../core/api/contrato';
import {
  BarraDeComposicion,
  SegmentoDeComposicion,
  TonoDeSegmento,
} from '../../shared/barra-de-composicion/barra-de-composicion';
import { CifraDelControl, Control } from '../../shared/control/control';
import { formatearImporte } from '../../shared/formato/formatos';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { NOMBRE_DEL_TIPO } from './etapas-del-corte';

type Clave = keyof MontosDeCorrida;

/** Los términos de la ecuación de control, en el orden en que se muestran, con el color de su segmento. */
const TERMINOS: readonly (readonly [Clave, string, TonoDeSegmento])[] = [
  ['conciliadas', 'Conciliadas', 'exito'],
  ['pendientesLegitimas', 'Pendientes legítimas', 'neutro'],
  ['esperandoBanco', 'Esperando al banco', 'informacion'],
  ['propuestasDebiles', 'Cruces débiles por confirmar', 'advertencia'],
  ['erroresAbiertos', 'Errores abiertos', 'peligro'],
  ['sobrantes', 'Sobrantes', 'advertencia'],
  ['excluidos', 'Excluidas', 'neutro'],
  ['rechazadas', 'Rechazadas por el liquidador', 'neutro'],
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
  imports: [BarraDeComposicion, Control, FechaHoraPipe],
  templateUrl: './balance-de-la-corrida.html',
  styleUrl: './balance-de-la-corrida.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BalanceDeLaCorrida {
  readonly corrida = input.required<Corrida>();
  /** Si el corte aún tiene pendientes para cerrar: que la ecuación cuadre no lo deja listo (F5). */
  readonly quedanPendientes = input(false);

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
    return TERMINOS.map(([clave, texto, tono]) => ({ texto, conteo: resultados[clave], monto: montos[clave], tono }));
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
