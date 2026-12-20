import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Icono } from '../../shared/icono/icono';
import { Proceso } from '../../shared/proceso/proceso';

/** En qué va una carga que se está viendo: subiendo el archivo o esperando a que el servidor lo valide. */
export type FaseDeCarga = 'subiendo' | 'validando';

const BYTES_POR_UNIDAD = 1024;
const UNIDADES = ['kB', 'MB', 'GB'];
const DECIMALES = new Intl.NumberFormat('es-EC', { minimumFractionDigits: 1, maximumFractionDigits: 1 });

/**
 * La tarjeta de una carga en curso (AP-320), sobre la línea de estado común `conc-proceso` (N-03, AP-472). Mientras
 * sube, el avance real de la transferencia; mientras el servidor valida, una barra sin porcentaje, porque el servidor no
 * informa su avance: no se inventan porcentajes ni tiempos. Recibe datos simples para no depender de los clientes de la
 * API.
 */
@Component({
  selector: 'conc-avance-de-la-carga',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Proceso, Icono],
  template: `
    <conc-proceso class="progreso" [etiqueta]="'Avance de la carga de ' + nombre()" [porcentaje]="porcentaje()" [fase]="anuncioDeLaFase()">
      <div proceso-cabecera class="cabecera">
        <conc-icono nombre="documento" />
        <span class="mono nombre">{{ nombre() }}</span>
        @if (fase() === 'subiendo') {
          <span class="estado">{{ estado() }}</span>
        }
      </div>
      @if (fase() === 'subiendo') {
        <p class="detalle">{{ tamanos() }}</p>
      } @else {
        <p class="validando">
          Validando el archivo en el servidor…<span class="sin-movimiento"> Sigue trabajando.</span>
        </p>
        <p class="detalle">{{ espera() }}</p>
      }
    </conc-proceso>
  `,
  styles: `
    :host {
      display: block;
      margin-top: var(--conc-espacio-2);
    }
    .progreso {
      padding: var(--conc-espacio-3) var(--conc-espacio-3);
      border: 1px solid var(--conc-borde);
      border-radius: var(--conc-radio-control);
      background: var(--conc-superficie);
    }
    .cabecera {
      display: flex;
      align-items: center;
      gap: var(--conc-espacio-3);
    }
    .nombre {
      flex: 1;
      min-width: 0;
      overflow-wrap: anywhere;
    }
    .estado {
      flex-shrink: 0;
      font-variant-numeric: tabular-nums;
    }
    .detalle,
    .validando {
      margin: 0;
    }
    .detalle {
      font-size: var(--conc-tamano-leyenda);
      line-height: var(--conc-interlinea-leyenda);
      color: var(--conc-texto-secundario);
    }
    .sin-movimiento {
      display: none;
    }
    @media (prefers-reduced-motion: reduce) {
      span.sin-movimiento {
        display: inline;
      }
    }
  `,
})
export class AvanceDeLaCarga {
  readonly nombre = input.required<string>();
  readonly fase = input.required<FaseDeCarga>();
  /** Bytes enviados y su total, como los da el navegador; sin total, la subida va sin porcentaje. */
  readonly cargados = input(0);
  readonly total = input<number | null>(null);
  /** Lo que se pide mientras el servidor trabaja: la pantalla lo decide según el tipo de archivo. */
  readonly espera = input('No cierre esta pantalla.');

  /** El porcentaje subido, de 0 a 100; nulo mientras valida o si el navegador no da el total. */
  protected readonly porcentaje = computed(() => {
    const total = this.total();
    return this.fase() === 'subiendo' && total ? Math.min(100, Math.floor((this.cargados() * 100) / total)) : null;
  });

  protected readonly estado = computed(() => {
    const porcentaje = this.porcentaje();
    return porcentaje === null ? 'Subiendo…' : `Subiendo… ${porcentaje} %`;
  });

  protected readonly tamanos = computed(() => {
    const total = this.total();
    const cargados = formatearTamano(this.cargados());
    return total ? `${cargados} de ${formatearTamano(total)}` : cargados;
  });

  /** La fase que anuncia `conc-proceso`, con su tramo de 25 % mientras sube. */
  protected readonly anuncioDeLaFase = computed(() =>
    this.fase() === 'validando' ? `Validando ${this.nombre()} en el servidor` : `Subiendo ${this.nombre()}`,
  );
}

/** «3,2 MB»: el tamaño en la unidad más grande que no baje de 1, con un decimal; menos de 1 kB, en bytes. */
function formatearTamano(bytes: number): string {
  if (bytes < BYTES_POR_UNIDAD) {
    return `${bytes} B`;
  }
  let valor = bytes / BYTES_POR_UNIDAD;
  let unidad = 0;
  while (valor >= BYTES_POR_UNIDAD && unidad < UNIDADES.length - 1) {
    valor /= BYTES_POR_UNIDAD;
    unidad++;
  }
  return `${DECIMALES.format(valor)} ${UNIDADES[unidad]}`;
}
