import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Corrida, MontosDeCorrida } from '../../core/api/contrato';
import {
  BarraDeComposicion,
  SegmentoDeComposicion,
  TonoDeSegmento,
} from '../../shared/barra-de-composicion/barra-de-composicion';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Icono } from '../../shared/icono/icono';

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

/** «a, b y c»: los nombres de los términos sin vales, para decirlos en una frase. */
function enUnaFrase(nombres: string[]): string {
  return nombres.length < 2 ? nombres.join('') : `${nombres.slice(0, -1).join(', ')} y ${nombres[nombres.length - 1]}`;
}

/**
 * La composición del corte tras una corrida terminada (AP-240; rediseño, plan §7): cada término de la ecuación con su
 * número de vales y su importe, tal como los da el backend, en `conc-barra-de-composicion`. Solo se listan los términos
 * con vales; los demás se nombran en una frase. Nada se suma: el total y la diferencia son los del backend.
 */
@Component({
  selector: 'conc-balance-de-la-corrida',
  imports: [BarraDeComposicion, ImportePipe, Icono],
  templateUrl: './balance-de-la-corrida.html',
  styleUrl: './balance-de-la-corrida.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BalanceDeLaCorrida {
  readonly corrida = input.required<Corrida>();

  /** El balance de una preparación es el de la etapa 1; el de las demás, el de la conciliación (AP-293). */
  protected readonly titulo = computed(() =>
    this.corrida().tipo === 'PREPARACION' ? 'Composición tras la preparación' : 'Composición del corte',
  );
  protected readonly subtitulo = computed(() =>
    this.corrida().tipo === 'PREPARACION'
      ? 'Dónde quedó cada vale al terminar la preparación; lo resuelto después se ve arriba, al día'
      : 'Dónde quedó cada vale al terminar la última conciliación; lo resuelto después se ve arriba, al día',
  );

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
