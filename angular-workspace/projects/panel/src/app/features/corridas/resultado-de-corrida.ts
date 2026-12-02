import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Component, input } from '@angular/core';
import { Corrida } from '../../core/api/contrato';

/**
 * El resultado de una corrida con su ecuación de control término a término (HU-024). Muestra lo que calculó el backend:
 * no suma ni resta nada (R-10).
 */
@Component({
  selector: 'conc-resultado-de-corrida',
  imports: [EtiquetaDeEstado, ImportePipe],
  templateUrl: './resultado-de-corrida.html',
})
export class ResultadoDeCorrida {
  readonly corrida = input.required<Corrida>();
}
