import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { CorteDeBanco, ErrorDeConciliacion, Pagina, ResumenDeErrores } from './contrato';
import { API } from './ruta';

@Injectable({ providedIn: 'root' })
export class CortesApi {
  private readonly http = inject(HttpClient);

  delBanco(bancoId: number): Observable<CorteDeBanco[]> {
    return this.http.get<CorteDeBanco[]>(`${API}/cortes`, { params: { bancoId } });
  }

  resumenDeErrores(corteId: number): Observable<ResumenDeErrores> {
    return this.http.get<ResumenDeErrores>(`${API}/cortes/${corteId}/errores/resumen`);
  }

  errores(corteId: number, motivo: string | null, pagina: number, tamano: number): Observable<Pagina<ErrorDeConciliacion>> {
    let params = new HttpParams().set('page', pagina).set('size', tamano);
    if (motivo !== null) {
      params = params.set('motivo', motivo);
    }
    return this.http.get<Pagina<ErrorDeConciliacion>>(`${API}/cortes/${corteId}/errores`, { params });
  }
}
