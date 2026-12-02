import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import {
  EstadoDeExportacion,
  Exportacion,
  ExportacionGenerada,
  OpcionesDeExportacion,
  VistaPreviaDeExportacion,
} from './contrato';
import { API } from './ruta';

/** La plantilla de cuentas por cobrar, la única que se genera mientras la de otras cuentas por pagar espera (AP-228). */
export const PLANTILLA_CXC = 'CXC';

/** El archivo al ERP de un corte (OPA-038 a OPA-046). */
@Injectable({ providedIn: 'root' })
export class ExportacionesApi {
  private readonly http = inject(HttpClient);

  opciones(corteId: number): Observable<OpcionesDeExportacion> {
    return this.http.get<OpcionesDeExportacion>(`${API}/cortes/${corteId}/exportacion/opciones`);
  }

  /** Valida y muestra las primeras líneas sin guardar nada. */
  previsualizar(corteId: number, fechaContable: string, confirmarParcial: boolean): Observable<VistaPreviaDeExportacion> {
    return this.http.post<VistaPreviaDeExportacion>(`${API}/exportaciones/previsualizar`, {
      corteId,
      fechaContable,
      plantillas: [PLANTILLA_CXC],
      confirmarParcial,
    });
  }

  generar(corteId: number, fechaContable: string, confirmarParcial: boolean): Observable<ExportacionGenerada> {
    return this.http.post<ExportacionGenerada>(`${API}/exportaciones`, {
      corteId,
      fechaContable,
      plantillas: [PLANTILLA_CXC],
      confirmarParcial,
    });
  }

  /** Las exportaciones del corte, de la más reciente a la más antigua. */
  delCorte(corteId: number): Observable<Exportacion[]> {
    return this.http.get<Exportacion[]>(`${API}/exportaciones`, { params: new HttpParams().set('corteId', corteId) });
  }

  entregada(id: number): Observable<{ estado: EstadoDeExportacion }> {
    return this.http.post<{ estado: EstadoDeExportacion }>(`${API}/exportaciones/${id}/depositada`, {});
  }

  documento(id: number, numeroDocumentoErp: string, fechaImportacion: string): Observable<{ estado: EstadoDeExportacion }> {
    return this.http.post<{ estado: EstadoDeExportacion }>(`${API}/exportaciones/${id}/documento-erp`, {
      numeroDocumentoErp,
      fechaImportacion,
    });
  }

  rechazada(id: number, errorDetalle: string): Observable<{ estado: EstadoDeExportacion }> {
    return this.http.post<{ estado: EstadoDeExportacion }>(`${API}/exportaciones/${id}/fallida`, { errorDetalle });
  }

  /** Solo con la confirmación de que el ERP no importó el archivo (AP-228). */
  anular(id: number, motivo: string): Observable<{ estado: EstadoDeExportacion }> {
    return this.http.post<{ estado: EstadoDeExportacion }>(`${API}/exportaciones/${id}/anular`, {
      motivo,
      confirmaNoImportadaEnErp: true,
    });
  }

  /** La descarga es un enlace normal: el navegador manda la cookie de sesión y guarda el archivo. */
  rutaDelArchivo(id: number): string {
    return `${API}/exportaciones/${id}/archivo`;
  }
}
