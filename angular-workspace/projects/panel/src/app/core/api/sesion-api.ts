import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { UsuarioActual } from './contrato';
import { API } from './ruta';

@Injectable({ providedIn: 'root' })
export class SesionApi {
  private readonly http = inject(HttpClient);

  /** El acceso de prueba: solo existe en el perfil local del backend (AP-192). */
  iniciar(email: string): Observable<UsuarioActual> {
    return this.http.post<UsuarioActual>(`${API}/auth/login`, { email });
  }

  cerrar(): Observable<void> {
    return this.http.post<void>(`${API}/auth/logout`, null);
  }

  actual(): Observable<UsuarioActual> {
    return this.http.get<UsuarioActual>(`${API}/me`);
  }
}
