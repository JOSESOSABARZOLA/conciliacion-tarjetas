import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

/** CUI-32: la forma del contenido mientras carga, para que la página no salte; el lector de pantalla oye «Cargando». */
@Component({
  selector: 'conc-cargando',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="cargando" role="status" aria-live="polite" aria-busy="true">
      <span class="solo-lector">{{ texto() }}</span>
      @for (linea of lineasDeEsqueleto(); track $index) {
        <div class="linea" [style.width.%]="linea"></div>
      }
    </div>
  `,
  styles: `
    .cargando {
      display: flex;
      flex-direction: column;
      gap: 0.6rem;
      padding: 1rem 0;
    }
    .linea {
      height: 1rem;
      border-radius: var(--conc-radio-pequeno);
      background: var(--conc-esqueleto);
      animation: pulso 1.4s ease-in-out infinite;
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
  readonly texto = input('Cargando…');

  /** Anchos alternos, para que parezca texto y no una tabla vacía. */
  protected readonly lineasDeEsqueleto = computed(() =>
    Array.from({ length: this.lineas() }, (_, i) => [100, 85, 92, 70][i % 4]),
  );
}
