import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { MatProgressBarModule } from '@angular/material/progress-bar';

/** Cada cuánto se anuncia el avance al lector de pantalla, en puntos porcentuales. */
const TRAMO_DE_ANUNCIO = 25;

/**
 * UXC-35 (N-03, AP-472): la línea de estado de un proceso largo, la carga, la corrida o el reproceso (DESIGN.md,
 * «Línea de estado de proceso»). Siempre igual:
 * - la barra con el avance real del servidor, o sin porcentaje si no lo hay; en cola, sin barra (AP-391). No se inventa
 *   un porcentaje (UXR-02). Si el sistema pide menos movimiento, la barra sin porcentaje se queda quieta;
 * - si se le da una fase, el anuncio por `aria-live`, solo al cambiar de fase y por tramos de 25 %. La corrida y el
 *   reproceso no la dan: sus números cambian en cada sondeo y su anuncio es el de la pantalla (F23, AP-454).
 *
 * Lo que dice qué pasa lo pone cada pantalla con sus palabras: `[proceso-cabecera]` va encima de la barra y el resto,
 * como la ayuda o la falta de conexión, debajo. El fallo sigue en el aviso de cada pantalla, con su acción.
 */
@Component({
  selector: 'conc-proceso',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatProgressBarModule],
  template: `
    <ng-content select="[proceso-cabecera]" />
    @if (barra()) {
      @let valor = porcentaje();
      @if (valor !== null) {
        <mat-progress-bar mode="determinate" [value]="valor" [attr.aria-label]="etiqueta()" />
      } @else {
        <!-- Sin porcentaje: animada, o quieta si el sistema pide menos movimiento -->
        <mat-progress-bar class="con-movimiento" mode="indeterminate" [attr.aria-label]="etiqueta()" />
        <div class="sin-movimiento barra-quieta" role="progressbar" [attr.aria-label]="etiqueta()"></div>
      }
    }
    <ng-content />
    @if (fase()) {
      <p class="solo-lector" role="status" aria-live="polite">{{ anuncio() }}</p>
    }
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      gap: var(--conc-espacio-2);
    }
    mat-progress-bar {
      --mat-progress-bar-active-indicator-color: var(--conc-marca);
      --mat-progress-bar-track-color: var(--conc-marca-suave);
      --mat-progress-bar-active-indicator-height: 8px;
      --mat-progress-bar-track-height: 8px;
      --mat-progress-bar-track-shape: 4px;
      border-radius: var(--conc-radio-pequeno);
    }
    .barra-quieta {
      height: 8px;
      border-radius: var(--conc-radio-pequeno);
      background: var(--conc-marca-suave);
    }
    .sin-movimiento {
      display: none;
    }
    @media (prefers-reduced-motion: reduce) {
      .con-movimiento {
        display: none;
      }
      .sin-movimiento {
        display: block;
      }
    }
  `,
})
export class Proceso {
  /** El nombre de la barra para el lector de pantalla: «Corrida en curso», «Avance de la carga de reporte.xlsx». */
  readonly etiqueta = input.required<string>();
  /** El avance real del servidor, de 0 a 100; nulo si no lo hay. */
  readonly porcentaje = input<number | null>(null);
  /** Sin barra mientras espera en cola donde la pantalla lo pide: no hay una barra al 0 % (AP-391). */
  readonly barra = input(true);
  /** La fase, para el anuncio: «Subiendo reporte.xlsx». Sin fase, no hay región viva. */
  readonly fase = input('');

  /** Lo que oye el lector de pantalla: cada cambio de fase y cada 25 %, no cada sondeo. */
  protected readonly anuncio = computed(() => {
    const fase = this.fase();
    const porcentaje = this.porcentaje();
    return porcentaje === null || !this.barra()
      ? `${fase}.`
      : `${fase}: ${Math.floor(porcentaje / TRAMO_DE_ANUNCIO) * TRAMO_DE_ANUNCIO} %.`;
  });
}
