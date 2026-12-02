import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { Tablero } from './contrato';
import { API } from './ruta';

@Injectable({ providedIn: 'root' })
export class TableroApi {
  private readonly http = inject(HttpClient);

  /** El tablero de la semana que contiene ese día; sin día, el corte más reciente de cada liquidador. */
  deLaSemana(dia: string | null): Observable<Tablero> {
    const params = dia === null ? new HttpParams() : new HttpParams().set('semana', dia);
    return this.http.get<Tablero>(`${API}/dashboard`, { params });
  }
}
