import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { ImportePipe } from '../formato/importe-pipe';

/** El color de un segmento: los de las barras, que llegan a 3:1 sobre blanco (plan del rediseño §3.3). */
export type TonoDeSegmento = 'exito' | 'informacion' | 'advertencia' | 'peligro' | 'neutro';

/** Un término de la composición, con las cifras del backend. */
export interface SegmentoDeComposicion {
  texto: string;
  conteo: number;
  /** Importe como texto del backend. */
  monto: string;
  tono: TonoDeSegmento;
}

/**
 * Dónde está cada vale (rediseño, plan §6): una barra apilada y su leyenda en tabla. **No se muestra ningún número
 * calculado**: la tabla lleva las cifras del backend, y el total también. Cada segmento crece según su conteo
 * (`flex-grow`), así que es el navegador el que reparte el ancho al dibujar; la tabla es la alternativa textual.
 */
@Component({
  selector: 'conc-barra-de-composicion',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ImportePipe],
  template: `
    <div class="barra" aria-hidden="true">
      @for (segmento of conVales(); track segmento.texto) {
        <span [class]="'segmento segmento--' + segmento.tono" [style.flex-grow]="segmento.conteo"></span>
      }
    </div>
    <table class="tabla leyenda">
      <caption class="solo-lector">{{ titulo() }}</caption>
      <thead>
        <tr>
          <th scope="col">Categoría</th>
          <th scope="col" class="numero">Vales</th>
          <th scope="col" class="numero">Importe</th>
        </tr>
      </thead>
      <tbody>
        @for (segmento of segmentos(); track segmento.texto) {
          <tr>
            <th scope="row">
              <span [class]="'muestra segmento--' + segmento.tono" aria-hidden="true"></span>
              {{ segmento.texto }}
            </th>
            <td class="numero">{{ segmento.conteo }}</td>
            <td class="numero">{{ segmento.monto | importe }}</td>
          </tr>
        }
      </tbody>
      <tfoot>
        <tr>
          <th scope="row">{{ textoDelTotal() }}</th>
          <td class="numero">{{ total().conteo }}</td>
          <td class="numero">{{ total().monto | importe }}</td>
        </tr>
      </tfoot>
    </table>
  `,
  styles: `
    :host {
      display: block;
    }
    .barra {
      display: flex;
      gap: 2px;
      height: 14px;
      margin-bottom: 12px;
      border-radius: var(--conc-radio-pildora);
      overflow: hidden;
      background: var(--conc-separador);
    }
    .segmento {
      flex-basis: 0;
      min-width: 6px;
    }
    .muestra {
      display: inline-block;
      width: 10px;
      height: 10px;
      margin-right: 8px;
      border-radius: var(--conc-radio-pequeno);
      vertical-align: 0;
    }
    .segmento--exito {
      background: var(--conc-barra-exito);
    }
    .segmento--informacion {
      background: var(--conc-barra-informacion);
    }
    .segmento--advertencia {
      background: var(--conc-barra-advertencia);
    }
    .segmento--peligro {
      background: var(--conc-barra-peligro);
    }
    .segmento--neutro {
      background: var(--conc-barra-neutro);
    }
    .leyenda {
      margin: 0;
    }
    .leyenda tbody th {
      font-weight: 400;
    }
  `,
})
export class BarraDeComposicion {
  readonly titulo = input.required<string>();
  readonly segmentos = input.required<readonly SegmentoDeComposicion[]>();
  /** El total del backend: no es la suma de los segmentos que hace el panel. */
  readonly total = input.required<{ conteo: number; monto: string }>();
  readonly textoDelTotal = input('Total');

  /** En la barra solo los términos con vales; en la tabla, todos los que la pantalla pase. */
  protected readonly conVales = computed(() => this.segmentos().filter((segmento) => segmento.conteo > 0));
}
