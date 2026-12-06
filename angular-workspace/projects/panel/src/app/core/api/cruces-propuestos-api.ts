import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import {
  CandidataDeCruce,
  CruceConfirmado,
  CrucePropuesto,
  EstadoDeCrucePropuesto,
  Pagina,
  ResultadoDeConfirmarCruces,
} from './contrato';
import { API } from './ruta';

/** Los cruces propuestos de un corte entre un vale y una cuenta por cobrar (OPA-030 a OPA-034; AP-264). */
@Injectable({ providedIn: 'root' })
export class CrucesPropuestosApi {
  private readonly http = inject(HttpClient);

  delCorte(corteId: number, estado: EstadoDeCrucePropuesto, pagina: number, tamano: number): Observable<Pagina<CrucePropuesto>> {
    const params = new HttpParams().set('estado', estado).set('page', pagina).set('size', tamano);
    return this.http.get<Pagina<CrucePropuesto>>(`${API}/cortes/${corteId}/matches-debiles`, { params });
  }

  /** La cuenta por cobrar propuesta y las que se pueden elegir en su lugar. */
  candidatas(matchId: number): Observable<{ candidatas: CandidataDeCruce[] }> {
    return this.http.get<{ candidatas: CandidataDeCruce[] }>(`${API}/matches/${matchId}/candidatas`);
  }

  /** Confirma la propuesta o, con otra candidata, cruza el vale con ella. */
  confirmar(matchId: number, partidaElegidaId: number | null = null): Observable<CruceConfirmado> {
    const cuerpo = partidaElegidaId === null ? {} : { partidaElegidaId };
    return this.http.post<CruceConfirmado>(`${API}/matches/${matchId}/confirmar`, cuerpo);
  }

  rechazar(matchId: number, motivo: string): Observable<{ estado: string }> {
    return this.http.post<{ estado: string }>(`${API}/matches/${matchId}/rechazar`, { motivo });
  }

  /** Cada cruce se confirma o se rechaza por separado; si alguno tiene candidatas alternas, no se confirma ninguno. */
  confirmarVarios(matchIds: number[]): Observable<ResultadoDeConfirmarCruces> {
    return this.http.post<ResultadoDeConfirmarCruces>(`${API}/matches/confirmar-lote`, { matchIds });
  }
}
