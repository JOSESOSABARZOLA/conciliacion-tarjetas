import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { Banco } from './contrato';
import { API } from './ruta';

@Injectable({ providedIn: 'root' })
export class BancosApi {
  private readonly http = inject(HttpClient);

  todos(): Observable<Banco[]> {
    return this.http.get<Banco[]>(`${API}/bancos`);
  }
}
