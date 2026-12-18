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
        @if (pagina().totalPages > 1) {
          <div class="pasar">
            <span class="numero-de-pagina">Página {{ pagina().page + 1 }} de {{ conMiles(pagina().totalPages) }}</span>
            <button mat-stroked-button type="button" [disabled]="pagina().page === 0" (click)="ir(-1)">
              <conc-icono nombre="anterior" />
              Anterior
            </button>
            <button
              mat-stroked-button
              type="button"
              [disabled]="pagina().page + 1 >= pagina().totalPages"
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
      gap: 8px 16px;
      margin-top: 12px;
      font-size: 0.8125rem;
      line-height: 1.125rem;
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
      gap: 8px;
    }
    .numero-de-pagina {
      margin-right: 4px;
      font-variant-numeric: tabular-nums;
    }
  `,
})
export class Paginacion {
  readonly pagina = input.required<MetadatosDePagina>();
  /** Qué se pagina, en plural: «vouchers», «archivos». */
  readonly nombre = input.required<string>();
  /** El número de la página que se pide, empezando en 0. */
  readonly cambio = output<number>();

  protected readonly rango = computed(() => {
    const { page, size, totalElements } = this.pagina();
    const desde = page * size + 1;
    const hasta = Math.min((page + 1) * size, totalElements);
    return `${conMiles(desde)}–${conMiles(hasta)} de ${conMiles(totalElements)} ${this.nombre()}`;
  });

  protected readonly conMiles = conMiles;

  protected ir(paso: -1 | 1): void {
    this.cambio.emit(this.pagina().page + paso);
  }
}

/** Un entero con punto de miles, como en Ecuador: 3567 → «3.567». */
function conMiles(numero: number): string {
  return String(numero).replace(/\B(?=(\d{3})+(?!\d))/g, '.');
}
