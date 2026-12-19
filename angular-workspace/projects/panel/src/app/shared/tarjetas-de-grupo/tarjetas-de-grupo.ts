import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { Icono } from '../icono/icono';
import { conMiles } from '../paginacion/paginacion';

/** Un grupo: un motivo de error, un resultado de liquidación o un estado de cruce. Las cifras, del servidor. */
export interface GrupoDeLista {
  valor: string;
  etiqueta: string;
  cantidad: number | null;
  /** El monto ya formateado con la tubería `importe`. */
  monto?: string | null;
  /** La acción sugerida del motivo, en errores. */
  sugerencia?: string | null;
  /** Pide una decisión: lleva el acento y su icono, no solo color. */
  pideAccion?: boolean;
}

/**
 * UXC-27: tarjetas por motivo o por resultado que sirven de filtro (UX-03 01 §3). Son botones con `aria-pressed`; la
 * elegida dice «Filtrando por…». Volver a pulsarla quita el filtro.
 */
@Component({
  selector: 'conc-tarjetas-de-grupo',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icono],
  template: `
    <div class="tarjetas-de-grupo" role="group" [attr.aria-label]="etiqueta()">
      @for (grupo of grupos(); track grupo.valor) {
        <button
          type="button"
          class="tarjeta-de-grupo"
          [class.pide-accion]="grupo.pideAccion"
          [class.elegida]="grupo.valor === elegido()"
          [attr.aria-pressed]="grupo.valor === elegido()"
          (click)="elegir.emit(grupo.valor === elegido() ? null : grupo.valor)"
        >
          <span class="nombre">
            @if (grupo.pideAccion) {
              <conc-icono nombre="alerta" />
              <span class="solo-lector">Pide acción: </span>
            }
            {{ grupo.etiqueta }}
          </span>
          @if (grupo.cantidad !== null) {
            <span class="cantidad">{{ conMiles(grupo.cantidad) }}</span>
          }
          @if (grupo.monto) {
            <span class="monto">{{ grupo.monto }}</span>
          }
          @if (grupo.sugerencia) {
            <span class="sugerencia">{{ grupo.sugerencia }}</span>
          }
          @if (grupo.valor === elegido()) {
            <span class="filtrando">Filtrando por este grupo</span>
          }
        </button>
      }
    </div>
  `,
  styles: `
    .tarjetas-de-grupo {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(10rem, 1fr));
      gap: var(--conc-espacio-3);
      margin-bottom: var(--conc-espacio-4);
    }
    .tarjeta-de-grupo {
      display: flex;
      flex-direction: column;
      align-items: flex-start;
      gap: var(--conc-espacio-1);
      padding: var(--conc-espacio-3) var(--conc-espacio-4);
      border: var(--conc-borde-ancho) solid var(--conc-borde);
      border-radius: var(--conc-radio-tarjeta);
      font: var(--conc-tipo-cuerpo);
      text-align: left;
      color: var(--conc-texto);
      background: var(--conc-superficie);
      cursor: pointer;
    }
    .tarjeta-de-grupo:hover {
      background: var(--conc-fila-hover);
    }
    .pide-accion {
      box-shadow: inset 0 var(--conc-acento-ancho) 0 var(--conc-barra-advertencia);
    }
    .elegida {
      border-color: var(--conc-marca);
      background: var(--conc-marca-suave);
    }
    .nombre {
      display: inline-flex;
      align-items: center;
      gap: var(--conc-espacio-1);
      font-weight: var(--conc-peso-semi);
    }
    .cantidad {
      font: var(--conc-tipo-titulo-dialogo);
      font-weight: var(--conc-peso-fuerte);
      font-variant-numeric: tabular-nums;
    }
    .monto {
      font-variant-numeric: tabular-nums;
    }
    .sugerencia,
    .filtrando {
      font: var(--conc-tipo-ayuda);
      color: var(--conc-texto-secundario);
    }
    .elegida .filtrando {
      color: var(--conc-marca-intenso);
    }
  `,
})
export class TarjetasDeGrupo {
  /** El nombre del grupo de botones: «Errores pendientes por motivo». */
  readonly etiqueta = input.required<string>();
  readonly grupos = input.required<readonly GrupoDeLista[]>();
  readonly elegido = input<string | null>(null);
  /** El grupo elegido, o `null` para quitar el filtro. */
  readonly elegir = output<string | null>();

  protected readonly conMiles = conMiles;
}
