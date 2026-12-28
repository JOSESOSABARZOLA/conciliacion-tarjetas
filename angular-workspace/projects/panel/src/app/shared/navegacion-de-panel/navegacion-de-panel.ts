import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Icono } from '../icono/icono';

/** Dónde está el registro abierto en la página visible de su lista, y los de al lado. */
export interface Vecinos<T> {
  /** Desde 1; nula si ya no está en la página, por ejemplo tras decidirlo. */
  posicion: number | null;
  total: number;
  anterior: T | null;
  siguiente: T | null;
}

/**
 * Los vecinos del registro abierto. Si salió de la lista al decidirlo, `lugar` es el índice que ocupaba: el siguiente es
 * el que ahora está en su sitio. Nulo si no está en la página y no se sabe dónde estaba: no hay por dónde seguir.
 */
export function vecinosDe<T>(filas: readonly T[], esElAbierto: (fila: T) => boolean, lugar: number | null = null): Vecinos<T> | null {
  const indice = filas.findIndex(esElAbierto);
  if (indice >= 0) {
    return { posicion: indice + 1, total: filas.length, anterior: filas[indice - 1] ?? null, siguiente: filas[indice + 1] ?? null };
  }
  if (lugar === null || lugar < 0 || filas.length === 0) {
    return null;
  }
  return { posicion: null, total: filas.length, anterior: filas[lugar - 1] ?? null, siguiente: filas[lugar] ?? null };
}

/**
 * M08: pasar al registro anterior o al siguiente sin cerrar el panel (DESIGN.md, Paneles laterales, Navegación). Va en la
 * cabecera de `conc-panel-lateral`, en su hueco `panel-navegacion`. Recorre la página visible, dice la posición y la
 * anuncia. En los extremos, los botones se deshabilitan sin perder el foco.
 */
@Component({
  selector: 'conc-navegacion-de-panel',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icono, MatButtonModule, MatTooltipModule],
  template: `
    @if (vecinos().posicion; as posicion) {
      <span class="posicion" aria-hidden="true">{{ posicion }} de {{ vecinos().total }}</span>
    }
    <span class="solo-lector" aria-live="polite">{{ anuncio() }}</span>
    <button
      mat-icon-button
      type="button"
      class="anterior"
      [attr.aria-label]="nombre() + ' anterior'"
      [matTooltip]="nombre() + ' anterior'"
      [disabled]="vecinos().anterior === null"
      [disabledInteractive]="true"
      (click)="anterior.emit()"
    >
      <conc-icono nombre="siguiente" />
    </button>
    <button
      mat-icon-button
      type="button"
      [attr.aria-label]="nombre() + ' siguiente'"
      [matTooltip]="nombre() + ' siguiente'"
      [disabled]="vecinos().siguiente === null"
      [disabledInteractive]="true"
      (click)="siguiente.emit()"
    >
      <conc-icono nombre="siguiente" />
    </button>
  `,
  styles: `
    :host {
      display: flex;
      align-items: center;
    }
    .posicion {
      margin-right: var(--conc-espacio-1);
      font: var(--conc-tipo-ayuda);
      font-variant-numeric: tabular-nums;
      white-space: nowrap;
      color: var(--conc-texto-secundario);
    }
    .anterior conc-icono {
      transform: scaleX(-1);
    }
  `,
})
export class NavegacionDePanel {
  readonly vecinos = input.required<Vecinos<unknown>>();
  /** Qué se recorre, en singular y con mayúscula: «Error», «Vale», «Liquidación». */
  readonly nombre = input.required<string>();
  readonly anterior = output<void>();
  readonly siguiente = output<void>();

  protected readonly anuncio = computed(() => {
    const { posicion, total } = this.vecinos();
    return posicion === null ? '' : `${this.nombre()} ${posicion} de ${total} en esta página`;
  });
}
