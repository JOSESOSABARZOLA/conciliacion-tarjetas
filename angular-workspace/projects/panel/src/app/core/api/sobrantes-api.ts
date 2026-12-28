import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ErrorDeConciliacion, Pagina, Sobrante, SobrantesDerivados } from './contrato';
import { API } from './ruta';

/** Los sobrantes (OPA-035 a OPA-037). */
@Injectable({ providedIn: 'root' })
export class SobrantesApi {
  private readonly http = inject(HttpClient);

  /** Activos e histórico, de la fecha más reciente a la más antigua. */
  lista(corteId: number | null, estado: string | null, pagina: number, tamano: number, orden: string): Observable<Pagina<Sobrante>> {
    let params = new HttpParams().set('page', pagina).set('size', tamano).set('sort', orden);
    if (corteId !== null) {
      params = params.set('corteId', corteId);
    }
    if (estado !== null) {
      params = params.set('estado', estado);
    }
    return this.http.get<Pagina<Sobrante>>(`${API}/sobrantes`, { params });
  }

  /** Confirma la derivación de sobrantes registrados; es idempotente (AP-225). */
  derivar(sobranteIds: number[]): Observable<SobrantesDerivados> {
    return this.http.post<SobrantesDerivados>(`${API}/sobrantes/derivar`, { sobranteIds });
  }

  /** Anula el sobrante y abre un error nuevo para su vale (AP-028). */
  devolver(sobranteId: number, motivo: string): Observable<ErrorDeConciliacion> {
    return this.http.post<ErrorDeConciliacion>(`${API}/sobrantes/${sobranteId}/devolver-a-errores`, { motivo });
  }
}
