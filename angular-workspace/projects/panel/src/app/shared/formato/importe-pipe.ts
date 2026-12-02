import { Pipe, PipeTransform } from '@angular/core';
import { formatearImporte } from './formatos';

/** Un importe del backend con el formato de Ecuador (CUI-23): «USD 1.520,30». */
@Pipe({ name: 'importe' })
export class ImportePipe implements PipeTransform {
  transform(importe: string | null | undefined): string {
    return formatearImporte(importe);
  }
}
