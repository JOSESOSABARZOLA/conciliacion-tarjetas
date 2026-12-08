import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { Corrida, CorridaLanzada, EtapaDeCorrida, Progreso } from './contrato';
import { API } from './ruta';

@Injectable({ providedIn: 'root' })
export class CorridasApi {
  private readonly http = inject(HttpClient);

  /** Lanza la etapa 1 (preparar) o la 3 (conciliar con AX) del corte (OPA-013; AP-293). */
  lanzar(bancoId: number, corteId: number, etapa: EtapaDeCorrida): Observable<CorridaLanzada> {
    return this.http.post<CorridaLanzada>(`${API}/corridas`, { bancoId, corteId, etapa });
  }

  corrida(id: number): Observable<Corrida> {
    return this.http.get<Corrida>(`${API}/corridas/${id}`);
  }

  /** El avance de la corrida, que el panel sondea mientras se ejecuta (OPA-016). */
  progreso(id: number): Observable<Progreso> {
    return this.http.get<Progreso>(`${API}/corridas/${id}/progreso`);
  }

  /** El resumen en Excel (OPA-020): un enlace que el navegador descarga con la sesión. */
  rutaDelResumen(id: number): string {
    return `${API}/corridas/${id}/resumen.xlsx`;
  }
}
