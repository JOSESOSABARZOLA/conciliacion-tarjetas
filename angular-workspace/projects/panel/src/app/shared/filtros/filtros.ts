import { BreakpointObserver } from '@angular/cdk/layout';
import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { map } from 'rxjs';
import { Icono } from '../icono/icono';
import { hasta, PUNTOS_DE_CORTE } from '../medidas/medidas';

/**
 * UXC-06: los filtros de una lista (UX-02 04; UXA-22). La pantalla pone sus campos y chips dentro; la pieza añade
 * «Limpiar filtros», el resumen de los activos (anunciado) y, por debajo de 720 px, el botón «Filtros (n)» que los
 * pliega. **No escribe la dirección**: la pantalla guarda los filtros con `estado-de-lista` y avisa aquí de cuáles
 * están activos.
 */
@Component({
  selector: 'conc-filtros',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatButtonModule, Icono],
  template: `
    <section class="filtros-de-la-lista" [attr.aria-label]="etiqueta()">
      @if (estrecha()) {
        <button
          mat-stroked-button
          type="button"
          class="plegar"
          [attr.aria-expanded]="abiertos()"
          [attr.aria-controls]="idDeLosCampos"
          (click)="abiertos.set(!abiertos())"
        >
          <conc-icono nombre="lupa" />
          Filtros{{ activos().length > 0 ? ' (' + activos().length + ')' : '' }}
        </button>
      }
      <div class="campos" [id]="idDeLosCampos" [hidden]="estrecha() && !abiertos()">
        <ng-content />
        @if (activos().length > 0) {
          <button mat-button type="button" class="limpiar" (click)="limpiar.emit()">Limpiar filtros</button>
        }
      </div>
      <p class="resumen" role="status">{{ resumen() }}</p>
    </section>
  `,
  styles: `
    @use 'puntos-de-corte' as pc;

    .filtros-de-la-lista {
      margin-bottom: var(--conc-espacio-4);
    }
    .campos {
      display: flex;
      flex-wrap: wrap;
      align-items: flex-start;
      gap: var(--conc-espacio-3);
    }
    .campos[hidden] {
      display: none;
    }
    .plegar {
      margin-bottom: var(--conc-espacio-3);
    }
    .resumen {
      margin: var(--conc-espacio-2) 0 0;
      font: var(--conc-tipo-ayuda);
      color: var(--conc-texto-secundario);
    }
    .resumen:empty {
      display: none;
    }
    @include pc.hasta(pc.$medio) {
      .campos {
        flex-direction: column;
        align-items: stretch;
      }
    }
  `,
})
export class Filtros {
  private static siguiente = 0;
  /** El nombre de la región: «Filtros de los errores». */
  readonly etiqueta = input('Filtros');
  /** Los filtros activos, ya en palabras: «Estado: Abierto». La pantalla los arma con el catálogo de estados. */
  readonly activos = input<readonly string[]>([]);
  readonly limpiar = output<void>();

  protected readonly idDeLosCampos = `filtros-${++Filtros.siguiente}`;
  protected readonly abiertos = signal(false);
  protected readonly estrecha = toSignal(
    inject(BreakpointObserver)
      .observe(hasta(PUNTOS_DE_CORTE.medio))
      .pipe(map((estado) => estado.matches)),
    { initialValue: false },
  );
  protected readonly resumen = computed(() => {
    const activos = this.activos();
    if (activos.length === 0) {
      return '';
    }
    return `${activos.length === 1 ? '1 filtro activo' : `${activos.length} filtros activos`}: ${activos.join(' · ')}`;
  });
}
