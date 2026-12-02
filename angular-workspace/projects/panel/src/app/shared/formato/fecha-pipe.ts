import { Pipe, PipeTransform } from '@angular/core';
import { formatearFecha } from './formatos';

/** Una fecha con el formato de Ecuador (CUI-23): «17-nov-2026». */
@Pipe({ name: 'fecha' })
export class FechaPipe implements PipeTransform {
  transform(valor: string | null | undefined): string {
    return formatearFecha(valor);
  }
}
