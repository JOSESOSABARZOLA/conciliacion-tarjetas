import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';

/** Una opción del filtro. El conteo, solo si lo da el servidor: el panel no cuenta (plan del rediseño §4, C6). */
export interface OpcionDeFiltro {
  valor: string;
  texto: string;
  conteo?: number | null;
}

/**
 * Chips de filtro de una sola elección (rediseño, plan §6), con `aria-pressed` en cada uno. No escribe la dirección:
 * la pantalla recibe `cambio` y guarda el filtro con su propia lógica, como hace el corte con su lista.
 */
@Component({
  selector: 'conc-chips-de-filtro',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="chips" role="group" [attr.aria-label]="etiqueta()">
      @for (opcion of opciones(); track opcion.valor) {
        <button
          type="button"
          class="chip"
          [attr.aria-pressed]="opcion.valor === elegido()"
          (click)="elegir(opcion.valor)"
        >
          <span>{{ opcion.texto }}</span>
          @if (opcion.conteo !== null && opcion.conteo !== undefined) {
            <span class="conteo">{{ opcion.conteo }}</span>
          }
        </button>
      }
    </div>
  `,
  styles: `
    .chips {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
    .chip {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      min-height: 40px;
      padding: 0 14px;
      border-radius: 999px;
      border: 1px solid var(--conc-borde-control);
      background: var(--conc-superficie);
      color: var(--conc-texto);
      font: inherit;
      font-size: 13px;
      line-height: 18px;
      font-weight: 500;
      cursor: pointer;
    }
    .chip:hover {
      background: var(--conc-fondo);
    }
    .chip[aria-pressed='true'] {
      background: var(--conc-marca-suave);
      border-color: var(--conc-marca);
      color: var(--conc-marca-intenso);
      font-weight: 600;
    }
    .conteo {
      font-weight: 600;
      font-variant-numeric: tabular-nums;
      color: var(--conc-texto-secundario);
    }
    .chip[aria-pressed='true'] .conteo {
      color: var(--conc-marca-intenso);
    }
  `,
})
export class ChipsDeFiltro {
  /** Lo que filtra, para el lector de pantalla: «Filtrar por estado». */
  readonly etiqueta = input.required<string>();
  readonly opciones = input.required<readonly OpcionDeFiltro[]>();
  readonly elegido = input<string>('');
  readonly cambio = output<string>();

  protected elegir(valor: string): void {
    if (valor !== this.elegido()) {
      this.cambio.emit(valor);
    }
  }
}
