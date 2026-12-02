import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { UsuarioNombre } from './contrato';
import { API } from './ruta';

/** Los usuarios (OPA-080). */
@Injectable({ providedIn: 'root' })
export class UsuariosApi {
  private readonly http = inject(HttpClient);

  /** Id y nombre de cada usuario, activo o no, para asignar y filtrar. */
  nombres(): Observable<UsuarioNombre[]> {
    return this.http.get<UsuarioNombre[]>(`${API}/usuarios/nombres`);
  }
}
