import { inject, Injectable, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { UsuarioActual } from '../api/contrato';
import { SesionApi } from '../api/sesion-api';

/** Quién está en la sesión. Los permisos los decide el servidor; esto solo ordena lo que se ve. */
@Injectable({ providedIn: 'root' })
export class Sesion {
  private readonly api = inject(SesionApi);
  /** Sin definir mientras no se ha preguntado al servidor. */
  private readonly estado = signal<UsuarioActual | null | undefined>(undefined);

  readonly usuario = this.estado.asReadonly();

  async cargar(): Promise<UsuarioActual | null> {
    const conocido = this.estado();
    if (conocido !== undefined) {
      return conocido;
    }
    try {
      const usuario = await firstValueFrom(this.api.actual());
      this.estado.set(usuario);
      return usuario;
    } catch {
      this.estado.set(null);
      return null;
    }
  }

  /** Tras iniciar la sesión, el servidor renueva el token antifalsificación: una consulta lo trae. */
  async iniciar(email: string): Promise<UsuarioActual> {
    const usuario = await firstValueFrom(this.api.iniciar(email));
    await firstValueFrom(this.api.actual());
    this.estado.set(usuario);
    return usuario;
  }

  async cerrar(): Promise<void> {
    try {
      await firstValueFrom(this.api.cerrar());
    } finally {
      this.estado.set(null);
    }
  }

  olvidar(): void {
    this.estado.set(null);
  }

  tieneRol(roles: readonly string[]): boolean {
    const usuario = this.estado();
    return !!usuario && roles.includes(usuario.rol);
  }
}
