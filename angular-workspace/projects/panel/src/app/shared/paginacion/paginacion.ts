import { ChangeDetectionStrategy, Component, computed, effect, ElementRef, inject, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatTooltip } from '@angular/material/tooltip';
import { Icono } from '../icono/icono';

/** Lo que dice el servidor de una página: cuál es, de qué tamaño, cuántos elementos y cuántas páginas hay. */
export interface MetadatosDePagina {
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

/** Los tamaños de página para elegir en las listas que pagina el servidor; el primero, por omisión (AP-057 §6.2; N10). */
export const TAMANOS_DE_PAGINA = [50, 100, 200] as const;

/** Con más páginas que estas, el número de página es un campo para saltar a otra (N09). */
const PAGINAS_SIN_CAMPO = 5;

/**
 * La paginación con contexto (plan de la iteración 2, 1.9): «1–50 de 3.567 vouchers» y «Página 1 de 72», con Primera,
 * Anterior, Siguiente y Última, y con el número de página como campo si hay más de cinco (N09). Al cambiar de página, la
 * lista que tiene justo antes vuelve arriba. El total y las páginas son los del servidor. El «1–50» sale del número y el tamaño de la página:
 * es el formato de los metadatos de la página, no una cifra del negocio (I2-D8, AP-316).
 */
@Component({
  selector: 'conc-paginacion',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatButtonModule, MatTooltip, Icono],
  template: `
    @if (pagina().totalElements > 0) {
      <nav class="paginacion" [attr.aria-label]="'Páginas de ' + nombre()">
        <p class="rango">{{ rango() }}</p>
        @if (tamanos(); as opciones) {
          <label class="tamano">
            Filas por página
            <select [value]="pagina().size" (change)="elegirTamano($event)">
              @for (opcion of opciones; track opcion) {
                <option [value]="opcion" [selected]="opcion === pagina().size">{{ opcion }}</option>
              }
            </select>
          </label>
        }
        @if (pagina().totalPages > 1) {
          <!-- En los extremos, deshabilitados sin perder el foco y con la página en que está como motivo (UXV-16) -->
          <div class="pasar">
            @if (conCampo()) {
              <label class="ir-a">
                Página
                <input
                  #campo
                  type="text"
                  inputmode="numeric"
                  autocomplete="off"
                  aria-label="Ir a la página"
                  [attr.aria-describedby]="id"
                  [value]="conMiles(pagina().page + 1)"
                  (change)="irALaEscrita(campo)"
                />
                de {{ conMiles(pagina().totalPages) }}
              </label>
            }
            <span class="numero-de-pagina" [class.solo-lector]="conCampo()" [id]="id"
              >Página {{ conMiles(pagina().page + 1) }} de {{ conMiles(pagina().totalPages) }}</span
            >
            <button
              mat-icon-button
              type="button"
              aria-label="Primera página"
              matTooltip="Primera página"
              [disabled]="enLaPrimera()"
              [disabledInteractive]="true"
              [attr.aria-describedby]="enLaPrimera() ? id : null"
              (click)="ir(0)"
            >
              <!-- Las dobles puntas, aquí y no en conc-icono: ese va en la carga inicial, que está en su límite -->
              <svg class="doble" viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path d="M18 6l-6 6 6 6M11 6l-6 6 6 6" /></svg>
            </button>
            <button
              mat-stroked-button
              type="button"
              [disabled]="enLaPrimera()"
              [disabledInteractive]="true"
              [attr.aria-describedby]="enLaPrimera() ? id : null"
              (click)="ir(pagina().page - 1)"
            >
              <conc-icono nombre="anterior" />
              <span class="nombre">Anterior</span>
            </button>
            <button
              mat-stroked-button
              type="button"
              [disabled]="enLaUltima()"
              [disabledInteractive]="true"
              [attr.aria-describedby]="enLaUltima() ? id : null"
              (click)="ir(pagina().page + 1)"
            >
              <span class="nombre">Siguiente</span>
              <conc-icono nombre="siguiente" />
            </button>
            <button
              mat-icon-button
              type="button"
              aria-label="Última página"
              matTooltip="Última página"
              [disabled]="enLaUltima()"
              [disabledInteractive]="true"
              [attr.aria-describedby]="enLaUltima() ? id : null"
              (click)="ir(pagina().totalPages - 1)"
            >
              <svg class="doble" viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path d="M6 6l6 6-6 6M13 6l6 6-6 6" /></svg>
            </button>
          </div>
        }
      </nav>
    }
  `,
  styles: `
    @use 'puntos-de-corte' as pc;

    .paginacion {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: var(--conc-espacio-2) var(--conc-espacio-4);
      margin-top: var(--conc-espacio-3);
      font-size: var(--conc-tamano-ayuda);
      line-height: var(--conc-interlinea-ayuda);
      color: var(--conc-texto-secundario);
    }
    .rango {
      margin: 0;
      font-variant-numeric: tabular-nums;
    }
    /* Los botones de solo icono, del alto de los de texto que tienen al lado */
    .pasar {
      --mat-icon-button-state-layer-size: 40px;
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--conc-espacio-2);
    }
    .tamano {
      display: inline-flex;
      align-items: center;
      gap: var(--conc-espacio-2);
    }
    .doble {
      display: block;
      width: 1.25rem;
      margin: auto;
      fill: none;
      stroke: currentColor;
      stroke-width: 2;
      stroke-linecap: round;
      stroke-linejoin: round;
    }
    .ir-a {
      display: inline-flex;
      align-items: center;
      gap: var(--conc-espacio-2);
      white-space: nowrap;
      font-variant-numeric: tabular-nums;
    }
    .ir-a input {
      width: 4rem;
      box-sizing: border-box;
      text-align: right;
    }
    .tamano select,
    .ir-a input {
      min-height: 32px;
      padding: 0 var(--conc-espacio-2);
      border: var(--conc-borde-ancho) solid var(--conc-borde-control);
      border-radius: var(--conc-radio-control);
      font: inherit;
      color: var(--conc-texto);
      background: var(--conc-superficie);
    }
    .numero-de-pagina {
      font-variant-numeric: tabular-nums;
    }
    /* En estrecho, el rango arriba y los botones debajo; «Anterior» y «Siguiente» dejan ver solo su icono (N09) */
    @include pc.hasta(pc.$medio) {
      .pasar {
        width: 100%;
      }
      .ir-a,
      .numero-de-pagina:not(.solo-lector) {
        width: 100%;
      }
      .nombre {
        position: absolute;
        width: 1px;
        height: 1px;
        overflow: hidden;
        clip-path: inset(50%);
      }
    }
  `,
})
export class Paginacion {
  /** Para enlazar el número de página como motivo de un botón deshabilitado. */
  protected readonly id = `numero-de-pagina-${++instancias}`;
  readonly pagina = input.required<MetadatosDePagina>();
  /** Qué se pagina, en plural: «vouchers», «archivos». */
  readonly nombre = input.required<string>();
  /** El número de la página que se pide, empezando en 0. */
  readonly cambio = output<number>();
  /** Los tamaños de página que la persona puede elegir (50, 100 y 200, AP-057 §6.2); sin ellos, no se ofrece. */
  readonly tamanos = input<readonly number[] | null>(null);
  /** El tamaño elegido; la pantalla vuelve a la primera página. */
  readonly cambioDeTamano = output<number>();

  protected readonly rango = computed(() => {
    const { page, size, totalElements } = this.pagina();
    const desde = page * size + 1;
    const hasta = Math.min((page + 1) * size, totalElements);
    return `${conMiles(desde)}–${conMiles(hasta)} de ${conMiles(totalElements)} ${this.nombre()}`;
  });

  protected readonly conMiles = conMiles;

  protected elegirTamano(evento: Event): void {
    const tamano = Number((evento.target as HTMLSelectElement).value);
    if (this.tamanos()?.includes(tamano)) {
      this.cambioDeTamano.emit(tamano);
    }
  }

  protected readonly enLaPrimera = computed(() => this.pagina().page === 0);
  protected readonly enLaUltima = computed(() => this.pagina().page + 1 >= this.pagina().totalPages);
  protected readonly conCampo = computed(() => this.pagina().totalPages > PAGINAS_SIN_CAMPO);
  private readonly elemento = inject<ElementRef<HTMLElement>>(ElementRef);

  constructor() {
    let anterior: string | null = null;
    effect(() => {
      const { page, size } = this.pagina();
      const actual = `${page}-${size}`;
      if (anterior !== null && anterior !== actual) {
        this.volverArriba();
      }
      anterior = actual;
    });
  }

  protected ir(destino: number): void {
    if (destino === this.pagina().page || destino < 0 || destino >= this.pagina().totalPages) {
      return;
    }
    this.cambio.emit(destino);
  }

  /** Enter o salir del campo: la página escrita, o la más cercana si no existe; lo que no es un número se descarta. */
  protected irALaEscrita(campo: HTMLInputElement): void {
    const escrito = campo.value.replace(/[.\s]/g, '');
    const { page, totalPages } = this.pagina();
    const destino = /^-?\d+$/.test(escrito) ? Math.min(Math.max(Number(escrito), 1), totalPages) - 1 : page;
    campo.value = conMiles(destino + 1);
    this.ir(destino);
  }

  /** La lista vuelve a su primera fila: dentro de su caja y, si su principio quedó por encima de la vista, en la página. */
  private volverArriba(): void {
    const lista = this.elemento.nativeElement.previousElementSibling;
    if (!lista) {
      return;
    }
    lista.scrollTop = 0;
    if (lista.getBoundingClientRect().top < 0) {
      lista.scrollIntoView?.({ block: 'start' });
    }
  }
}

let instancias = 0;

/** Un entero con punto de miles, como en Ecuador: 3567 → «3.567». */
export function conMiles(numero: number): string {
  return String(numero).replace(/\B(?=(\d{3})+(?!\d))/g, '.');
}
