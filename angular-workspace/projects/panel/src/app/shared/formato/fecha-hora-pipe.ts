import { Pipe, PipeTransform } from '@angular/core';
import { formatearFechaHora } from './formatos';

/** Una marca de tiempo en la hora de Ecuador (CUI-23): «01-dic-2026 20:38». */
@Pipe({ name: 'fechaHora' })
export class FechaHoraPipe implements PipeTransform {
  transform(valor: string | null | undefined): string {
    return formatearFechaHora(valor);
  }
}
