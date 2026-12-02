import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Icono, NombreDeIcono } from '../icono/icono';

/** Por qué está vacío: la primera vez, el «estado feliz» (nada pendiente) o un filtro sin resultados (CUI-24). */
export type TipoDeVacio = 'vacio' | 'exito' | 'sin-resultados';

const ICONO: Record<TipoDeVacio, NombreDeIcono> = { vacio: 'punto', exito: 'verificacion', 'sin-resultados': 'lupa' };

/** CUI-24: en lugar de una tabla en blanco, un mensaje y, si la hay, la acción que sigue (va como contenido). */
@Component({
  selector: 'conc-estado-vacio',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icono],
  template: `
    <div class="vacio" [class.vacio--exito]="tipo() === 'exito'" role="status">
      <conc-icono [nombre]="icono()" />
      <p>{{ mensaje() }}</p>
      <ng-content />
    </div>
  `,
  styles: `
    .vacio {
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 0.5rem;
      padding: 2rem 1rem;
      color: var(--mat-sys-on-surface-variant);
      border: 1px dashed var(--mat-sys-outline-variant);
      border-radius: 0.5rem;
      text-align: center;
      font-size: 1.25rem;
    }
    .vacio p {
      margin: 0;
      font: var(--mat-sys-body-large);
    }
    .vacio--exito {
      color: var(--conc-exito);
      border-color: var(--conc-exito);
    }
  `,
})
export class EstadoVacio {
  readonly mensaje = input.required<string>();
  readonly tipo = input<TipoDeVacio>('vacio');

  protected readonly icono = computed(() => ICONO[this.tipo()]);
}
