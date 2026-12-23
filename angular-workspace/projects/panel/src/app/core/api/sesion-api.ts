import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ModoDeAcceso, UsuarioActual } from './contrato';
import { API } from './ruta';

@Injectable({ providedIn: 'root' })
export class SesionApi {
  private readonly http = inject(HttpClient);

  /** Con contraseña fuera del perfil local (DEC-075); el acceso de prueba del perfil local solo pide el correo (AP-192). */
  iniciar(email: string, password?: string): Observable<UsuarioActual> {
    return this.http.post<UsuarioActual>(`${API}/auth/login`, password === undefined ? { email } : { email, password });
  }

  /** Qué pide el panel para entrar (OPA-093). */
  modo(): Observable<ModoDeAcceso> {
    return this.http.get<ModoDeAcceso>(`${API}/auth/modo`);
  }

  /** Cambiar la propia contraseña (OPA-094). */
  cambiarClave(claveActual: string, claveNueva: string): Observable<void> {
    return this.http.post<void>(`${API}/auth/clave`, { claveActual, claveNueva });
  }

  cerrar(): Observable<void> {
    return this.http.post<void>(`${API}/auth/logout`, null);
  }

  actual(): Observable<UsuarioActual> {
    return this.http.get<UsuarioActual>(`${API}/me`);
  }
}
