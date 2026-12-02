import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { Exportable, Pagina, TipoDeExportable } from './contrato';
import { API } from './ruta';

/** Los exportables del periodo (OPA-047 a OPA-049). */
@Injectable({ providedIn: 'root' })
export class ExportablesApi {
  private readonly http = inject(HttpClient);

  /** Descargas por enlace: el servidor genera el Excel, lo archiva con su huella y audita la descarga. */
  rutaDeLoConciliado(corteId: number): string {
    return `${API}/cortes/${corteId}/exportables/conciliado.xlsx`;
  }

  rutaDeLosErrores(corteId: number): string {
    return `${API}/cortes/${corteId}/exportables/errores.xlsx`;
  }

  /** El Excel archivado, tal cual, sin volver a generarlo (OPA-079). */
  rutaDelArchivado(id: number): string {
    return `${API}/exportables/${id}/archivo`;
  }

  historial(
    bancoId: number | null,
    tipo: TipoDeExportable | null,
    pagina: number,
    tamano: number,
  ): Observable<Pagina<Exportable>> {
    let params = new HttpParams().set('page', pagina).set('size', tamano);
    if (bancoId !== null) {
      params = params.set('bancoId', bancoId);
    }
    if (tipo !== null) {
      params = params.set('tipo', tipo);
    }
    return this.http.get<Pagina<Exportable>>(`${API}/exportables`, { params });
  }
}
