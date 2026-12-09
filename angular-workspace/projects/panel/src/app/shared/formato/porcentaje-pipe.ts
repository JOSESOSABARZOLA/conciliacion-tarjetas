import { Pipe, PipeTransform } from '@angular/core';
import { formatearPorcentaje } from './formatos';

/** El porcentaje del backend con coma decimal y su signo: «26.32» → «26,32 %» (D5). */
@Pipe({ name: 'porcentaje' })
export class PorcentajePipe implements PipeTransform {
  transform(porcentaje: string | null | undefined): string {
    return formatearPorcentaje(porcentaje);
  }
}
