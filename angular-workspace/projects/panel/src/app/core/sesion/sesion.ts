import { inject, Injectable, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ModoDeAcceso, UsuarioActual } from '../api/contrato';
import { SesionApi } from '../api/sesion-api';

/** Quién está en la sesión. Los permisos los decide el servidor; esto solo ordena lo que se ve. */
@Injectable({ providedIn: 'root' })
export class Sesion {
  private readonly api = inject(SesionApi);
  /** Sin definir mientras no se ha preguntado al servidor. */
  private readonly estado = signal<UsuarioActual | null | undefined>(undefined);

  readonly usuario = this.estado.asReadonly();
  /** Qué pide el panel para entrar (OPA-093); sin definir mientras no se ha preguntado. */
  private readonly modoDeAcceso = signal<ModoDeAcceso | undefined>(undefined);
  readonly modo = this.modoDeAcceso.asReadonly();

  /**
   * El modo de acceso del servidor, una vez por carga del panel. Si no responde, se pide la contraseña: el acceso de
   * prueba la ignora y así nunca falta donde hace falta.
   */
  async cargarModo(): Promise<ModoDeAcceso> {
    const conocido = this.modoDeAcceso();
    if (conocido) {
      return conocido;
    }
    try {
      const modo = await firstValueFrom(this.api.modo());
      this.modoDeAcceso.set(modo);
      return modo;
    } catch {
      const porOmision: ModoDeAcceso = { modo: 'CONTRASENA' };
      this.modoDeAcceso.set(porOmision);
      return porOmision;
    }
  }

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
  async iniciar(email: string, password?: string): Promise<UsuarioActual> {
    const usuario = await firstValueFrom(this.api.iniciar(email, password));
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

  /** Cambia la propia contraseña (OPA-094); después, la sesión ya no tiene que cambiarla. */
  async cambiarClave(claveActual: string, claveNueva: string): Promise<void> {
    await firstValueFrom(this.api.cambiarClave(claveActual, claveNueva));
    this.estado.update((usuario) => (usuario ? { ...usuario, cambiarClave: false } : usuario));
  }

  olvidar(): void {
    this.estado.set(null);
  }

  tieneRol(roles: readonly string[]): boolean {
    const usuario = this.estado();
    return !!usuario && roles.includes(usuario.rol);
  }
}
