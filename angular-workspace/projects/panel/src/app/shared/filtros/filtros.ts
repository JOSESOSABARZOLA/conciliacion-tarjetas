import { BreakpointObserver } from '@angular/cdk/layout';
import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  inject,
  Injector,
  input,
  output,
  signal,
} from '@angular/core';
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
          <button mat-button type="button" class="limpiar" (click)="limpiarTodos()">Limpiar filtros</button>
        }
      </div>
      @if (quitables() && activos().length > 0) {
        <!-- DESIGN.md, chips de filtro: los aplicados, a la vista aunque los campos estén plegados, y se quitan uno a uno
             (F7 de la crítica del UX-07, AP-454). El nombre empieza por el texto visible (2.5.3). -->
        <ul class="aplicados" aria-label="Filtros aplicados">
          @for (activo of activos(); track activo; let indice = $index) {
            <li>
              <button
                type="button"
                class="aplicado"
                [attr.aria-label]="activo + ', quitar este filtro'"
                (click)="quitarFiltro(indice)"
              >
                {{ activo }}
                <conc-icono nombre="cerrar" />
              </button>
            </li>
          }
        </ul>
      }
      <p class="resumen" [class.solo-lector]="quitables()" role="status">{{ resumen() }}</p>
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
    .aplicados {
      display: flex;
      flex-wrap: wrap;
      gap: var(--conc-espacio-2);
      margin: var(--conc-espacio-3) 0 0;
      padding: 0;
      list-style: none;
    }
    /* Como el chip elegido de conc-chips-de-filtro: aplicado, en Azul VERIS suave con texto intenso; un control de 40 px
       con el radio de los controles */
    .aplicado {
      display: inline-flex;
      align-items: center;
      gap: var(--conc-espacio-2);
      min-height: var(--conc-alto-control);
      padding: 0 var(--conc-espacio-2) 0 var(--conc-espacio-3);
      border: var(--conc-borde-ancho) solid var(--conc-marca);
      border-radius: var(--conc-radio-control);
      background: var(--conc-marca-suave);
      color: var(--conc-marca-intenso);
      font: var(--conc-tipo-ayuda);
      font-weight: var(--conc-peso-semi);
      cursor: pointer;
    }
    .aplicado:hover {
      background: var(--conc-marca-tenue);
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
  /** Con `quitables`, los activos se muestran como chips que se quitan uno a uno; `quitar` dice cuál, por su posición. */
  readonly quitables = input(false);
  readonly quitar = output<number>();

  private readonly anfitrion = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly inyector = inject(Injector);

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

  /** Avisa a la pantalla y deja el foco en el primer filtro: el botón desaparece al no quedar ninguno (DESIGN.md, Filtros). */
  protected limpiarTodos(): void {
    this.limpiar.emit();
    afterNextRender(() => this.enfocarElPrimerFiltro(), { injector: this.inyector });
  }

  private enfocarElPrimerFiltro(): void {
    const raiz = this.anfitrion.nativeElement;
    const destino =
      raiz.querySelector<HTMLElement>('.plegar') ??
      raiz.querySelector<HTMLElement>('.campos input, .campos [role="combobox"], .campos button');
    destino?.focus();
  }

  /**
   * Avisa a la pantalla y, cuando la lista de chips se redibuja, deja el foco en el chip que ocupa su lugar, en el
   * anterior si era el último o, sin chips, en el primer campo: nunca se pierde en la página (2.4.3).
   */
  protected quitarFiltro(indice: number): void {
    this.quitar.emit(indice);
    afterNextRender(
      () => {
        const chips = Array.from(this.anfitrion.nativeElement.querySelectorAll<HTMLElement>('.aplicado'));
        const destino = chips[Math.min(indice, chips.length - 1)];
        if (destino) {
          destino.focus();
        } else {
          this.enfocarElPrimerFiltro();
        }
      },
      { injector: this.inyector },
    );
  }
}
