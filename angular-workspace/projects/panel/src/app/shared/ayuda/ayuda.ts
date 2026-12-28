import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { MatTooltip } from '@angular/material/tooltip';
import { Icono } from '../icono/icono';

/**
 * N05: qué significa un término, en un botón «i» junto a él (DESIGN.md, Tooltips). Se abre con el puntero, con el foco
 * del teclado y al tocar; Esc lo cierra. Nunca lleva un error, un motivo de bloqueo ni una acción: lo que hace falta
 * para decidir va escrito en la pantalla.
 */
@Component({
  selector: 'conc-ayuda',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatTooltip, Icono],
  // El toque abre con `click`: los gestos de Material esperan una pulsación larga, que nadie descubre
  template: `
    <button
      #ayuda="matTooltip"
      type="button"
      class="ayuda"
      [matTooltip]="texto()"
      matTooltipTouchGestures="off"
      [attr.aria-label]="'Qué es ' + termino()"
      (click)="ayuda.show()"
    >
      <conc-icono nombre="informacion" />
    </button>
  `,
  styles: `
    :host {
      display: inline-flex;
      vertical-align: middle;
    }
    .ayuda {
      display: inline-grid;
      place-items: center;
      width: 24px;
      height: 24px;
      /* El área de 24 px no hace crecer la línea del término */
      margin-block: calc(-1 * var(--conc-espacio-1));
      padding: 0;
      border: 0;
      border-radius: 50%;
      background: none;
      font-size: var(--conc-tamano-ayuda);
      color: var(--conc-texto-secundario);
      cursor: help;
    }
    .ayuda:hover {
      color: var(--conc-marca-intenso);
    }
    .ayuda conc-icono {
      display: flex;
    }
  `,
})
export class Ayuda {
  /** El término con su artículo, para el nombre del botón: «el valor a pagar». */
  readonly termino = input.required<string>();
  readonly texto = input.required<string>();
}
