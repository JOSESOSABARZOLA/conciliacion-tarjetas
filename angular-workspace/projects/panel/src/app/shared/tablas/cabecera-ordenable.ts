import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';

/** El sentido de un orden, como lo escribe la API: «voucher,asc». */
export type SentidoDelOrden = 'asc' | 'desc';

/**
 * Una cabecera que ordena la lista por su columna (N08): `<th scope="col" conc-ordenable campo="lote" …>Lote</th>`. El
 * nombre es un botón y el icono dice el sentido; para el lector de pantalla lo dice `aria-sort`, solo en la columna que
 * ordena. No ordena nada por su cuenta: emite el orden que hay que pedir al servidor, que ordena la lista entera y no la
 * página. Solo va en las columnas que la API ordena.
 */
@Component({
  // Un atributo del `th`: un elemento propio dentro de la fila no sería una celda
  // eslint-disable-next-line @angular-eslint/component-selector
  selector: 'th[conc-ordenable]',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[attr.aria-sort]': 'ariaSort()' },
  template: `
    <button type="button" [class.activa]="sentido() !== null" (click)="ordenar.emit(siguiente())">
      <ng-content />
      <!-- Aquí y no en conc-icono: ese va en la carga inicial, que está en su límite -->
      <svg viewBox="0 0 24 24" width="1em" height="1em" aria-hidden="true" focusable="false">
        <path [attr.d]="trazo()" />
      </svg>
    </button>
  `,
  styles: `
    button {
      position: relative;
      min-height: 24px;
      padding: 0;
      border: 0;
      background: none;
      font: inherit;
      text-align: inherit;
      color: inherit;
      cursor: pointer;
    }
    button:hover {
      color: var(--conc-texto);
    }
    button.activa {
      color: var(--conc-marca-intenso);
    }
    /* En el relleno de la celda: no ensancha la columna ni separa el nombre de sus cifras, alineadas a la derecha */
    svg {
      position: absolute;
      inset: 0 auto 0 100%;
      margin-block: auto;
      fill: none;
      stroke: currentColor;
      stroke-width: 2.5;
      stroke-linecap: round;
      stroke-linejoin: round;
    }
  `,
})
export class CabeceraOrdenable {
  /** El campo como lo llama la API. */
  readonly campo = input.required<string>();
  /** El orden vigente de la lista: «campo,asc» o «campo,desc». */
  readonly orden = input.required<string>();
  /** El primer sentido al elegir la columna: en fechas e importes, de mayor a menor. */
  readonly primero = input<SentidoDelOrden>('asc');
  /** El orden que se pide al pulsar. */
  readonly ordenar = output<string>();

  protected readonly sentido = computed<SentidoDelOrden | null>(() => {
    const [campo, sentido] = this.orden().split(',');
    return campo === this.campo() ? (sentido as SentidoDelOrden) : null;
  });
  protected readonly ariaSort = computed(() => {
    const sentido = this.sentido();
    return sentido === null ? null : sentido === 'asc' ? 'ascending' : 'descending';
  });
  /** Una flecha arriba o abajo en la columna que ordena; en las demás, las dos puntas. */
  protected readonly trazo = computed(() => {
    const sentido = this.sentido();
    return sentido === null ? 'M8 10l4-4 4 4M8 14l4 4 4-4' : sentido === 'asc' ? 'M12 19V5M6 11l6-6 6 6' : 'M12 5v14M6 13l6 6 6-6';
  });
  protected readonly siguiente = computed(() => {
    const sentido = this.sentido();
    return `${this.campo()},${sentido === null ? this.primero() : sentido === 'asc' ? 'desc' : 'asc'}`;
  });
}
