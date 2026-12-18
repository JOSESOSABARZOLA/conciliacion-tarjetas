import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { conMiles } from '../paginacion/paginacion';

/**
 * UXC-07 (CUI-14): la barra de las filas elegidas, fija abajo del contenido, con cuántas hay, las acciones del lote
 * (la pantalla las pone dentro) y «Quitar selección» (UX-02 04; UXA-22). Aparece al elegir la primera fila. La cantidad
 * se anuncia sin mover el foco.
 */
@Component({
  selector: 'conc-barra-de-seleccion',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatButtonModule],
  template: `
    @if (cuantos() > 0) {
      <section class="barra-de-seleccion" [attr.aria-label]="'Acciones sobre ' + nombre() + ' elegidos'">
        <p class="cuantos" role="status">{{ texto() }}</p>
        <div class="acciones-del-lote"><ng-content /></div>
        <button mat-button type="button" (click)="quitar.emit()">Quitar selección</button>
      </section>
    }
  `,
  styles: `
    .barra-de-seleccion {
      position: sticky;
      bottom: 0;
      z-index: var(--conc-capa-fija);
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--conc-espacio-2) var(--conc-espacio-4);
      margin-top: var(--conc-espacio-3);
      padding: var(--conc-espacio-2) var(--conc-espacio-4);
      border: var(--conc-borde-ancho) solid var(--conc-borde);
      border-radius: var(--conc-radio-control);
      background: var(--conc-superficie);
      box-shadow: var(--conc-sombra-fija);
    }
    .cuantos {
      margin: 0;
      font-weight: var(--conc-peso-semi);
      font-variant-numeric: tabular-nums;
    }
    .acciones-del-lote {
      display: flex;
      flex-wrap: wrap;
      gap: var(--conc-espacio-2);
      margin-right: auto;
    }
  `,
})
export class BarraDeSeleccion {
  /** Cuántas filas hay elegidas: la cuenta es de la selección de la persona, no una cifra del negocio. */
  readonly cuantos = input.required<number>();
  /** Qué se elige, en plural: «errores», «sobrantes». */
  readonly nombre = input.required<string>();
  readonly quitar = output<void>();

  protected readonly texto = computed(() => {
    const cuantos = this.cuantos();
    return cuantos === 1 ? '1 elegido' : `${conMiles(cuantos)} elegidos`;
  });
}
