import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Icono } from '../icono/icono';

/** Una fila del comparador: el dato en los dos lados y si coincide, según el servidor. */
export interface FilaDeComparacion {
  dato: string;
  /** El nombre técnico del dato, que se muestra al lado en monoespaciada (el antes y el después de la auditoría, M17). */
  tecnico?: string;
  /** Los valores ya formateados (importes con la tubería `importe`, fechas con `fecha`). */
  a: string | null;
  b: string | null;
  /** `true` coincide, `false` no coincide, `null` no se compara. Lo dice el servidor: el panel no compara importes. */
  coincide: boolean | null;
  /** Una llave del cruce: se resalta. */
  llave?: boolean;
  /** En una fila que no se compara, lo que se dice en lugar del resultado (por ejemplo, «Solo en el ERP»). */
  nota?: string;
}

/**
 * UXC-26 (CUI-13): un lado frente al otro, fila por fila, con el resultado en icono y texto (UX-03 01 §3). Lo que no
 * coincide va primero. Se usa en el vale, los cruces, el rastro del error y «¿Cuál es el pago?». No calcula: muestra
 * lo que llega.
 */
@Component({
  selector: 'conc-comparador',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icono],
  template: `
    <div class="caja-tabla">
      <table class="tabla comparador">
        <caption [class.solo-lector]="!titulo()">{{ titulo() || 'Comparación de ' + ladoA() + ' y ' + ladoB() }}</caption>
        <thead>
          <tr>
            <th scope="col">Dato</th>
            <th scope="col">{{ ladoA() }}</th>
            <th scope="col">{{ ladoB() }}</th>
            <th scope="col">Resultado</th>
          </tr>
        </thead>
        <tbody>
          @for (fila of ordenadas(); track fila.tecnico ?? fila.dato) {
            <tr [class.no-coincide]="fila.coincide === false">
              <th scope="row">
                {{ fila.dato }}
                @if (fila.tecnico) {
                  <span class="mono tecnico">{{ fila.tecnico }}</span>
                }
                @if (fila.llave) {
                  <span class="llave">llave</span>
                }
              </th>
              <td class="valor">{{ fila.a ?? '—' }}</td>
              <td class="valor">{{ fila.b ?? '—' }}</td>
              <td class="resultado">
                @switch (fila.coincide) {
                  @case (true) {
                    <span class="coincide"><conc-icono nombre="verificacion" /> {{ textoIgual() }}</span>
                  }
                  @case (false) {
                    <span class="difiere"><conc-icono nombre="alerta" /> {{ textoDistinto() }}</span>
                  }
                  @default {
                    <span class="texto-secundario">{{ fila.nota ?? '—' }}</span>
                  }
                }
              </td>
            </tr>
          }
        </tbody>
      </table>
    </div>
  `,
  styles: `
    .comparador th[scope='row'] {
      font-weight: var(--conc-peso-dato);
      color: var(--conc-texto-secundario);
    }
    .tecnico {
      font-weight: var(--conc-peso-normal);
    }
    .valor {
      font-variant-numeric: tabular-nums;
      overflow-wrap: break-word;
    }
    .no-coincide .valor {
      font-weight: var(--conc-peso-semi);
    }
    .llave {
      display: inline-block;
      margin-left: var(--conc-espacio-1);
      padding: 0 var(--conc-espacio-1);
      border-radius: var(--conc-radio-pildora);
      font: var(--conc-tipo-leyenda);
      color: var(--conc-texto);
      background: var(--conc-llave);
    }
    .coincide,
    .difiere {
      display: inline-flex;
      align-items: center;
      gap: var(--conc-espacio-1);
      white-space: nowrap;
    }
    .coincide {
      color: var(--conc-exito);
    }
    .difiere {
      font-weight: var(--conc-peso-semi);
      color: var(--conc-advertencia);
    }
  `,
})
export class Comparador {
  readonly ladoA = input.required<string>();
  readonly ladoB = input.required<string>();
  readonly filas = input.required<readonly FilaDeComparacion[]>();
  /** Título visible; sin él, el de la tabla solo para el lector de pantalla. */
  readonly titulo = input<string | null>(null);
  /** El resultado en palabras: «Coincide» y «No coincide», o «Igual» y «Cambió» para el antes y el después. */
  readonly textoIgual = input('Coincide');
  readonly textoDistinto = input('No coincide');

  /** Lo que no coincide, primero; el resto, en el orden en que llega. */
  protected readonly ordenadas = computed(() => {
    const filas = this.filas();
    return [...filas.filter((fila) => fila.coincide === false), ...filas.filter((fila) => fila.coincide !== false)];
  });
}
