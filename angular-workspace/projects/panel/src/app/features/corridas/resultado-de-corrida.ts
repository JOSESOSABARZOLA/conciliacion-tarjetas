import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { Icono } from '../../shared/icono/icono';
import { Corrida } from '../../core/api/contrato';

/**
 * El resultado de una corrida con su ecuación de control término a término (HU-024). Muestra lo que calculó el backend:
 * no suma ni resta nada (R-10).
 */
@Component({
  selector: 'conc-resultado-de-corrida',
  imports: [EtiquetaDeEstado, ImportePipe, Icono],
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
      gap: 8px 12px;
    }
    .sello {
      margin: 4px 0 12px;
      font-size: 0.8125rem;
      line-height: 1.125rem;
    }
    .veredicto {
      display: flex;
      align-items: center;
      gap: 8px;
      margin: 0 0 12px;
    }
    .cuerpo {
      display: grid;
      grid-template-columns: minmax(0, 1fr);
      gap: 16px 32px;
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
      margin: 20px 0 8px;
      font-size: 0.875rem;
      line-height: 1.25rem;
      font-weight: 600;
    }
    .avisos {
      margin: 0;
      padding-left: 20px;
      color: var(--conc-advertencia);
    }
    .insumos {
      margin: 0;
      padding-left: 20px;
    }
    .insumos .huella {
      display: block;
      color: var(--conc-texto-secundario);
    }
  `,
})
export class ResultadoDeCorrida {
  readonly corrida = input.required<Corrida>();
}
