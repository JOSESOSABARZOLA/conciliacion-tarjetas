import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Alerta } from '../alerta/alerta';
import { conMiles } from '../paginacion/paginacion';

/** Una fila que no se hizo, con su motivo del servidor. */
export interface FilaNoHecha {
  /** Cómo se reconoce: «Vale 123», «Cruce 45». */
  objeto: string;
  motivo: string;
}

/**
 * UXC-29: el resultado de una acción sobre varias filas, fila por fila (UX-03 01 §3): cuántas se hicieron de las
 * elegidas y cuáles no, con su motivo. Se anuncia sin mover el foco. Las cantidades son las de la respuesta del servidor
 * y de la selección de la persona: no son cifras del negocio.
 */
@Component({
  selector: 'conc-resultado-de-lote',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Alerta],
  template: `
    <conc-alerta [papel]="noHechas().length > 0 ? 'advertencia' : 'exito'" anunciar="estado" variante="linea" [titulo]="resumen()">
      @if (noHechas().length > 0) {
        <ul class="no-hechas">
          @for (fila of noHechas(); track fila.objeto) {
            <li><strong>{{ fila.objeto }}:</strong> {{ fila.motivo }}</li>
          }
        </ul>
      }
    </conc-alerta>
  `,
  styles: `
    .no-hechas {
      margin: 0;
      padding-left: var(--conc-espacio-5);
    }
  `,
})
export class ResultadoDeLote {
  /** «Se confirmaron», «Se derivaron», «Se descartaron». */
  readonly accion = input.required<string>();
  readonly hechas = input.required<number>();
  readonly elegidas = input.required<number>();
  readonly noHechas = input<readonly FilaNoHecha[]>([]);

  protected readonly resumen = computed(() =>
    this.hechas() === this.elegidas()
      ? `${this.accion()} ${conMiles(this.hechas())}`
      : `${this.accion()} ${conMiles(this.hechas())} de ${conMiles(this.elegidas())}`,
  );
}
