import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Corrida } from '../../core/api/contrato';
import { CifraDelControl, Control } from '../../shared/control/control';
import { formatearImporte } from '../../shared/formato/formatos';

/**
 * El resultado de una corrida con su ecuación de control término a término (HU-024). Muestra lo que calculó el backend:
 * no suma ni resta nada (R-10).
 */
@Component({
  selector: 'conc-resultado-de-corrida',
  imports: [Control, EtiquetaDeEstado, ImportePipe],
  templateUrl: './resultado-de-corrida.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    @use 'puntos-de-corte' as pc;

    :host {
      display: block;
    }
    .cabecera {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--conc-espacio-2) var(--conc-espacio-3);
    }
    .sello {
      margin: var(--conc-espacio-1) 0 var(--conc-espacio-3);
      font-size: var(--conc-tamano-ayuda);
      line-height: var(--conc-interlinea-ayuda);
    }
    conc-control {
      display: block;
      margin-bottom: var(--conc-espacio-4);
    }
    .cuerpo {
      display: grid;
      grid-template-columns: minmax(0, 1fr);
      gap: var(--conc-espacio-4) var(--conc-espacio-8);
      align-items: start;
    }
    @include pc.desde(pc.$amplio) {
      .cuerpo {
        grid-template-columns: minmax(0, 3fr) minmax(16rem, 2fr);
      }
    }
    .datos {
      margin: 0;
    }
    h3 {
      margin: var(--conc-espacio-5) 0 var(--conc-espacio-2);
      font-size: var(--conc-tamano-cuerpo);
      line-height: var(--conc-interlinea-cuerpo);
      font-weight: var(--conc-peso-semi);
    }
    .avisos {
      margin: 0;
      padding-left: var(--conc-espacio-5);
      color: var(--conc-advertencia);
    }
    .insumos {
      margin: 0;
      padding-left: var(--conc-espacio-5);
    }
    .insumos .huella {
      display: block;
      color: var(--conc-texto-secundario);
    }
  `,
})
export class ResultadoDeCorrida {
  readonly corrida = input.required<Corrida>();

  /** La ecuación de control con las cifras del servidor y su veredicto, también cuando cuadra (UXC-25). */
  protected readonly cifras = computed<CifraDelControl[]>(() => {
    const resultados = this.corrida().resultados;
    if (!resultados) {
      return [];
    }
    return [
      { etiqueta: 'Declarado por el liquidador', valor: `${resultados.totalRegistros} registros`, detalle: formatearImporte(resultados.totalMonto) },
      {
        etiqueta: 'Diferencia de registros',
        valor: String(resultados.diferencia.conteo),
        destacada: !resultados.ecuacionOk,
      },
      { etiqueta: 'Diferencia de monto', valor: formatearImporte(resultados.diferencia.monto), destacada: !resultados.ecuacionOk },
    ];
  });
}
