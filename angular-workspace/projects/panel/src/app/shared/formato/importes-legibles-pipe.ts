import { Pipe, PipeTransform } from '@angular/core';
import { importesLegibles } from './formatos';

/** Una frase del backend con sus importes en el formato del panel (UXQ-07): «… vale por USD 197,23». */
@Pipe({ name: 'importesLegibles' })
export class ImportesLegiblesPipe implements PipeTransform {
  transform(texto: string | null | undefined): string | null {
    return importesLegibles(texto);
  }
}
