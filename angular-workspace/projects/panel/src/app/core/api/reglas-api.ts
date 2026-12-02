import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { DiferenciaDeReglas, ReglasDelLiquidador, VersionDeReglas } from './contrato';
import { API } from './ruta';

/** Las reglas por liquidador (OPA-059 a OPA-061). */
@Injectable({ providedIn: 'root' })
export class ReglasApi {
  private readonly http = inject(HttpClient);

  /** Sin banco, las de todos y las del pack común. */
  versiones(bancoId: number | null): Observable<VersionDeReglas[]> {
    const params = bancoId === null ? new HttpParams() : new HttpParams().set('bancoId', bancoId);
    return this.http.get<VersionDeReglas[]>(`${API}/bank-packs`, { params });
  }

  reglas(id: number): Observable<ReglasDelLiquidador> {
    return this.http.get<ReglasDelLiquidador>(`${API}/bank-packs/${id}`);
  }

  /** Qué cambió de `contra` a `id`. */
  diferencias(id: number, contra: number): Observable<DiferenciaDeReglas[]> {
    return this.http.get<DiferenciaDeReglas[]>(`${API}/bank-packs/${id}/diff`, {
      params: new HttpParams().set('contra', contra),
    });
  }
}
