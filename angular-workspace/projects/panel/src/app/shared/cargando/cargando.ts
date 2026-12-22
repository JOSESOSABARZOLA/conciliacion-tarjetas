import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

/**
 * CUI-32: la forma del contenido mientras carga, para que la página no salte; el lector de pantalla oye «Cargando». La
 * región de estado no lleva `aria-busy`: algunos lectores no anuncian una región ocupada, y el texto no se oiría (F18 de
 * la fase 04, AP-476). Lo ocupado es lo que se recarga, no el aviso.
 */
@Component({
  selector: 'conc-cargando',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="cargando" role="status" aria-live="polite">
      <span class="solo-lector">{{ texto() }}</span>
      @switch (forma()) {
        @case ('tabla') {
          <div class="linea cabecera"></div>
          @for (fila of filas(); track $index) {
            <div class="linea fila"></div>
          }
        }
        @case ('detalle') {
          @for (fila of filas(); track $index) {
            <div class="par"><div class="linea etiqueta"></div><div class="linea" [style.width.%]="lineasDeEsqueleto()[$index]"></div></div>
          }
        }
        @default {
          @for (linea of lineasDeEsqueleto(); track $index) {
            <div class="linea" [style.width.%]="linea"></div>
          }
        }
      }
    </div>
  `,
  styles: `
    .cargando {
      display: flex;
      flex-direction: column;
      gap: var(--conc-espacio-2);
      padding: var(--conc-espacio-4) 0;
    }
    .linea {
      height: 1rem;
      border-radius: var(--conc-radio-pequeno);
      background: var(--conc-esqueleto);
      animation: pulso 1.4s ease-in-out infinite;
    }
    .cabecera {
      height: 2rem;
    }
    .fila {
      height: var(--conc-alto-fila);
      opacity: 0.7;
    }
    .par {
      display: grid;
      grid-template-columns: 8rem 1fr;
      gap: var(--conc-espacio-4);
    }
    .etiqueta {
      width: 8rem;
    }
    @keyframes pulso {
      50% {
        opacity: 0.5;
      }
    }
    @media (prefers-reduced-motion: reduce) {
      .linea {
        animation: none;
      }
    }
  `,
})
export class Cargando {
  readonly lineas = input(3);
  /** La forma de lo que carga (UXC-14): líneas de texto, una tabla o pares de etiqueta y valor. Sin tarjetas (D2). */
  readonly forma = input<'lineas' | 'tabla' | 'detalle'>('lineas');
  readonly texto = input('Cargando…');

  /** Anchos alternos, para que parezca texto y no una tabla vacía. */
  protected readonly filas = computed(() => Array.from({ length: this.forma() === 'tabla' ? Math.max(this.lineas(), 5) : this.lineas() }));
  protected readonly lineasDeEsqueleto = computed(() =>
    Array.from({ length: this.lineas() }, (_, i) => [100, 85, 92, 70][i % 4]),
  );
}
