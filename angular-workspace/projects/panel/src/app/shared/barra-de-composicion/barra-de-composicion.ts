import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Params, RouterLink } from '@angular/router';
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
  /** A dónde lleva su nombre: la lista de sus vales, si la hay (F11 de la crítica 2 del UX-07). */
  enlace?: { ruta: readonly (string | number)[]; parametros: Params; queLleva: string } | null;
}

/**
 * Dónde está cada vale (rediseño, plan §6): una barra apilada y su leyenda en tabla. **No se muestra ningún número
 * calculado**: la tabla lleva las cifras del backend, y el total también. Cada segmento crece según su conteo
 * (`flex-grow`), así que es el navegador el que reparte el ancho al dibujar; la tabla es la alternativa textual.
 */
@Component({
  selector: 'conc-barra-de-composicion',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ImportePipe, RouterLink],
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
          <th scope="col" class="numero conteo">Vales</th>
          <th scope="col" class="numero">Importe</th>
        </tr>
      </thead>
      <tbody>
        @for (segmento of segmentos(); track segmento.texto) {
          <tr>
            <th scope="row">
              <span [class]="'muestra segmento--' + segmento.tono" aria-hidden="true"></span>
              <!-- El nombre empieza el nombre accesible del enlace (2.5.3); lo que añade, solo para el lector -->
              @if (segmento.enlace; as enlace) {
                <a class="pulsable" [routerLink]="enlace.ruta" [queryParams]="enlace.parametros"
                  >{{ segmento.texto }}<span class="solo-lector">, {{ enlace.queLleva }}</span></a
                >
              } @else {
                {{ segmento.texto }}
              }
              <span class="conteo-estrecho">{{ vales(segmento.conteo) }}</span>
            </th>
            <td class="numero conteo">{{ segmento.conteo }}</td>
            <td class="numero">{{ segmento.monto | importe }}</td>
          </tr>
        }
      </tbody>
      <tfoot>
        <tr>
          <th scope="row">
            {{ textoDelTotal() }}
            <span class="conteo-estrecho">{{ vales(total().conteo) }}</span>
          </th>
          <td class="numero conteo">{{ total().conteo }}</td>
          <td class="numero">{{ total().monto | importe }}</td>
        </tr>
      </tfoot>
    </table>
  `,
  styles: `
    @use 'puntos-de-corte' as pc;

    :host {
      /* El lado de la muestra de color: el conteo de pantalla estrecha se alinea con el texto que la sigue */
      --muestra: 10px;
      display: block;
    }
    /* Por debajo de 720 px, tres columnas no caben en 320 px: los vales van bajo el nombre de la categoría y la tabla
       queda en dos columnas (F21 de la crítica del UX-07, AP-454). Lo oculto con display: none tampoco se lee. */
    .conteo-estrecho {
      display: none;
      font: var(--conc-tipo-ayuda);
      color: var(--conc-texto-secundario);
    }
    @include pc.hasta(pc.$medio) {
      .conteo {
        display: none;
      }
      .conteo-estrecho {
        display: block;
        padding-left: calc(var(--muestra) + var(--conc-espacio-2));
      }
    }
    .barra {
      display: flex;
      gap: var(--conc-espacio-1);
      height: 14px;
      margin-bottom: var(--conc-espacio-3);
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
      width: var(--muestra);
      height: var(--muestra);
      margin-right: var(--conc-espacio-2);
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
      font-weight: var(--conc-peso-normal);
    }
  `,
})
export class BarraDeComposicion {
  readonly titulo = input.required<string>();
  readonly segmentos = input.required<readonly SegmentoDeComposicion[]>();
  /** El total del backend: no es la suma de los segmentos que hace el panel. */
  readonly total = input.required<{ conteo: number; monto: string }>();
  readonly textoDelTotal = input('Total');

  protected readonly vales = (conteo: number): string => (conteo === 1 ? '1 vale' : `${conteo} vales`);

  /** En la barra solo los términos con vales; en la tabla, todos los que la pantalla pase. */
  protected readonly conVales = computed(() => this.segmentos().filter((segmento) => segmento.conteo > 0));
}
