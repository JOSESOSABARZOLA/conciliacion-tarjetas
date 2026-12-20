import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Icono } from '../icono/icono';

/** Lo que dice el servidor de una página: cuál es, de qué tamaño, cuántos elementos y cuántas páginas hay. */
export interface MetadatosDePagina {
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

/**
 * La paginación con contexto (plan de la iteración 2, 1.9): «1–50 de 3.567 vouchers» y «Página 1 de 72», con
 * Anterior y Siguiente. El total y las páginas son los del servidor. El «1–50» sale del número y el tamaño de la página:
 * es el formato de los metadatos de la página, no una cifra del negocio (I2-D8, AP-316).
 */
@Component({
  selector: 'conc-paginacion',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatButtonModule, Icono],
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
          <div class="pasar">
            <span class="numero-de-pagina" [id]="id">Página {{ pagina().page + 1 }} de {{ conMiles(pagina().totalPages) }}</span>
            <!-- En los extremos, deshabilitados sin perder el foco y con la página en que está como motivo (UXV-16) -->
            <button
              mat-stroked-button
              type="button"
              [disabled]="pagina().page === 0"
              [disabledInteractive]="true"
              [attr.aria-describedby]="pagina().page === 0 ? id : null"
              (click)="ir(-1)"
            >
              <conc-icono nombre="anterior" />
              Anterior
            </button>
            <button
              mat-stroked-button
              type="button"
              [disabled]="pagina().page + 1 >= pagina().totalPages"
              [disabledInteractive]="true"
              [attr.aria-describedby]="pagina().page + 1 >= pagina().totalPages ? id : null"
              (click)="ir(1)"
            >
              Siguiente
              <conc-icono nombre="siguiente" />
            </button>
          </div>
        }
      </nav>
    }
  `,
  styles: `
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
    .pasar {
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
    .tamano select {
      min-height: 32px;
      padding: 0 var(--conc-espacio-2);
      border: var(--conc-borde-ancho) solid var(--conc-borde-control);
      border-radius: var(--conc-radio-control);
      font: inherit;
      color: var(--conc-texto);
      background: var(--conc-superficie);
    }
    .numero-de-pagina {
      margin-right: var(--conc-espacio-1);
      font-variant-numeric: tabular-nums;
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

  protected ir(paso: -1 | 1): void {
    const destino = this.pagina().page + paso;
    if (destino < 0 || destino >= this.pagina().totalPages) {
      return;
    }
    this.cambio.emit(destino);
  }
}

let instancias = 0;

/** Un entero con punto de miles, como en Ecuador: 3567 → «3.567». */
export function conMiles(numero: number): string {
  return String(numero).replace(/\B(?=(\d{3})+(?!\d))/g, '.');
}
