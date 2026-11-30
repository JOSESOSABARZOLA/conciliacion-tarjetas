import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { Corrida, CorridaLanzada } from './contrato';
import { API } from './ruta';

@Injectable({ providedIn: 'root' })
export class CorridasApi {
  private readonly http = inject(HttpClient);

  lanzar(bancoId: number, corteId: number): Observable<CorridaLanzada> {
    return this.http.post<CorridaLanzada>(`${API}/corridas`, { bancoId, corteId });
  }

  corrida(id: number): Observable<Corrida> {
    return this.http.get<Corrida>(`${API}/corridas/${id}`);
  }
}
