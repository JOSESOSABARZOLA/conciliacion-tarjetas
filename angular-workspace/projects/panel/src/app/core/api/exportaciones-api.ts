import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ExportacionGenerada } from './contrato';
import { API } from './ruta';

/** La plantilla de cuentas por cobrar, la única que se genera para la prueba funcional (AP-192). */
export const PLANTILLA_CXC = 'CXC';

@Injectable({ providedIn: 'root' })
export class ExportacionesApi {
  private readonly http = inject(HttpClient);

  generar(corteId: number, fechaContable: string, confirmarParcial: boolean): Observable<ExportacionGenerada> {
    return this.http.post<ExportacionGenerada>(`${API}/exportaciones`, {
      corteId,
      fechaContable,
      plantillas: [PLANTILLA_CXC],
      confirmarParcial,
    });
  }

  /** La descarga es un enlace normal: el navegador manda la cookie de sesión y guarda el archivo. */
  rutaDelArchivo(id: number): string {
    return `${API}/exportaciones/${id}/archivo`;
  }
}
