import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { Usuario, UsuarioCambio, UsuarioNombre, UsuarioNuevo } from './contrato';
import { API } from './ruta';

/** Los usuarios: sus nombres (OPA-080) y su gestión por el administrador (OPA-070 a OPA-072; DEC-075). */
@Injectable({ providedIn: 'root' })
export class UsuariosApi {
  private readonly http = inject(HttpClient);

  /** Id y nombre de cada usuario, activo o no, para asignar y filtrar. */
  nombres(): Observable<UsuarioNombre[]> {
    return this.http.get<UsuarioNombre[]>(`${API}/usuarios/nombres`);
  }

  /** Las personas usuarias, por nombre (solo el administrador). */
  lista(): Observable<Usuario[]> {
    return this.http.get<Usuario[]>(`${API}/usuarios`);
  }

  crear(usuario: UsuarioNuevo): Observable<Usuario> {
    return this.http.post<Usuario>(`${API}/usuarios`, usuario);
  }

  modificar(id: number, cambio: UsuarioCambio): Observable<Usuario> {
    return this.http.patch<Usuario>(`${API}/usuarios/${id}`, cambio);
  }
}
