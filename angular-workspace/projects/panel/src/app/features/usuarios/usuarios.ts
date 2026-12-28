import { Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom } from 'rxjs';
import { Usuario, UsuarioCambio, UsuarioNuevo } from '../../core/api/contrato';
import { UsuariosApi } from '../../core/api/usuarios-api';
import { conDiagnostico } from '../../core/http/con-diagnostico';
import { diagnosticoDe } from '../../core/http/problema';
import { Sesion } from '../../core/sesion/sesion';
import { Alerta } from '../../shared/alerta/alerta';
import { Cargando } from '../../shared/cargando/cargando';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { Icono } from '../../shared/icono/icono';
import { confirmar } from '../../shared/confirmacion/confirmacion';
import { AccionSobreUsuario, abrirDialogoDeUsuario, ROLES } from './dialogo-de-usuario';

/**
 * SCR-020: los usuarios del panel, solo para el administrador (DEC-075). Alta, edición, desactivar o reactivar, y una
 * contraseña temporal que desbloquea y obliga a cambiarla. Los usuarios no se borran: firman corridas, cruces y la
 * auditoría. Todo queda en la auditoría, sin la contraseña.
 */
@Component({
  selector: 'conc-usuarios',
  imports: [MatButtonModule, Encabezado, TarjetaDeDiagnostico, EstadoVacio, Cargando, Icono, FechaHoraPipe, Alerta],
  template: `
    <conc-encabezado titulo="Usuarios" contexto="Quién entra al panel y con qué rol">
      <button conc-acciones mat-flat-button type="button" (click)="abrir('nuevo')">
        <conc-icono nombre="mas" /> Nuevo usuario
      </button>
    </conc-encabezado>

    @if (aviso(); as texto) {
      <conc-alerta papel="exito" anunciar="estado" variante="linea">{{ texto }}</conc-alerta>
    }
    @if (error(); as diagnostico) {
      <conc-diagnostico [diagnostico]="diagnostico" />
    }

    @if (cargando()) {
      <conc-cargando forma="tabla" [lineas]="5" texto="Cargando los usuarios" />
    } @else if (usuarios().length === 0 && !error()) {
      <conc-estado-vacio mensaje="Todavía no hay usuarios." />
    } @else if (usuarios().length > 0) {
      <div class="caja-tabla caja-tabla--larga">
        <table class="tabla tabla--financiera">
          <caption class="solo-lector">Usuarios del panel</caption>
          <thead>
            <tr>
              <th scope="col">Nombre</th>
              <th scope="col">Correo</th>
              <th scope="col">Rol</th>
              <th scope="col">Estado</th>
              <th scope="col" class="fija-al-final">Acciones</th>
            </tr>
          </thead>
          <tbody>
            @for (usuario of usuarios(); track usuario.id) {
              <tr [class.inactivo]="!usuario.activo">
                <th scope="row">{{ usuario.nombre }}{{ usuario.id === propio() ? ' (usted)' : '' }}</th>
                <td>{{ usuario.email }}</td>
                <td>{{ nombreDelRol(usuario.rol) }}</td>
                <td class="estado">
                  <ul class="estados">
                    <li>{{ usuario.activo ? 'Activo' : 'Inactivo' }}</li>
                    @if (usuario.bloqueado) {
                      <li class="bloqueado">
                        <conc-icono nombre="candado" /> Bloqueado hasta {{ usuario.bloqueadoHasta | fechaHora }}
                      </li>
                    }
                    @if (usuario.cambiarClave) {
                      <li>Debe cambiar la contraseña</li>
                    }
                  </ul>
                </td>
                <td class="acciones fija-al-final">
                  <!-- Nadie se desactiva a sí mismo: el servidor lo rechaza. Va primero, para que «Editar» quede alineado en
                       todas las filas también cuando falta (M19) -->
                  @if (usuario.id !== propio()) {
                    <button
                      mat-button
                      type="button"
                      (click)="cambiarActivo(usuario)"
                      [attr.aria-label]="(usuario.activo ? 'Desactivar a ' : 'Reactivar a ') + usuario.nombre"
                    >
                      {{ usuario.activo ? 'Desactivar' : 'Reactivar' }}
                    </button>
                  }
                  <button mat-button type="button" (click)="abrir('editar', usuario)" [attr.aria-label]="'Editar a ' + usuario.nombre">
                    Editar
                  </button>
                  @if (conContrasena()) {
                    <button
                      mat-button
                      type="button"
                      (click)="abrir('clave', usuario)"
                      [attr.aria-label]="'Dar una contraseña temporal a ' + usuario.nombre"
                    >
                      Contraseña temporal
                    </button>
                  }
                </td>
              </tr>
            }
          </tbody>
        </table>
      </div>
    }
  `,
  styles: `
    /* El nombre y el estado se parten en líneas: ni uno largo ni un bloqueo quedan bajo la columna fija de acciones */
    .tabla.tabla--financiera tbody :is(th, .estado) {
      padding-block: var(--conc-espacio-2);
      white-space: normal;
    }
    tbody th {
      min-width: 9rem;
      max-width: 16rem;
      overflow-wrap: anywhere;
    }
    .estado {
      min-width: 10rem;
    }
    .estados {
      display: grid;
      gap: var(--conc-espacio-1);
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .bloqueado {
      display: flex;
      align-items: center;
      gap: var(--conc-espacio-1);
      color: var(--conc-peligro);
      font-weight: var(--conc-peso-dato);
    }
    .inactivo th,
    .inactivo td:not(.acciones) {
      color: var(--conc-texto-secundario);
    }
    .acciones {
      text-align: right;
      white-space: nowrap;
    }
  `,
})
export class Usuarios {
  private readonly api = inject(UsuariosApi);
  private readonly sesion = inject(Sesion);
  private readonly dialogo = inject(MatDialog);

  protected readonly usuarios = signal<Usuario[]>([]);
  protected readonly cargando = signal(true);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly aviso = signal<string | null>(null);
  protected readonly propio = computed(() => this.sesion.usuario()?.id);
  protected readonly conContrasena = computed(() => this.sesion.modo()?.modo === 'CONTRASENA');

  constructor() {
    void this.sesion.cargarModo();
    void this.cargar();
  }

  protected nombreDelRol(rol: string): string {
    return ROLES.find((uno) => uno.valor === rol)?.nombre ?? rol;
  }

  protected async abrir(accion: AccionSobreUsuario, usuario?: Usuario): Promise<void> {
    const modo = await this.sesion.cargarModo();
    const guardado = await abrirDialogoDeUsuario(this.dialogo, {
      accion,
      usuario,
      conContrasena: modo.modo === 'CONTRASENA',
      longitudMinima: modo.claveLongitudMinima ?? 8,
      guardar: (cuerpo) =>
        firstValueFrom(
          accion === 'nuevo' || !usuario
            ? this.api.crear(cuerpo as UsuarioNuevo)
            : this.api.modificar(usuario.id, cuerpo as UsuarioCambio),
        ),
    });
    if (guardado) {
      this.aviso.set(
        accion === 'nuevo'
          ? `Se dio de alta a ${guardado.nombre}.`
          : accion === 'clave'
            ? `${guardado.nombre} tiene una contraseña temporal: deberá cambiarla al entrar.`
            : `Se guardaron los cambios de ${guardado.nombre}.`,
      );
      await this.cargar();
    }
  }

  /** Quita o devuelve el acceso al panel, con su confirmación (N12, M19). */
  protected async cambiarActivo(usuario: Usuario): Promise<void> {
    const activo = !usuario.activo;
    const hecho = await confirmar(this.dialogo, {
      titulo: `¿${activo ? 'Reactivar' : 'Desactivar'} a ${usuario.nombre}?`,
      consecuencia: activo
        ? 'Podrá volver a entrar al panel con el rol que tenía.'
        : 'Deja de poder entrar al panel. Sus registros y su auditoría se conservan.',
      accion: activo ? 'Reactivar' : 'Desactivar',
      destructiva: !activo,
      guardar: async () => {
        await conDiagnostico(this.api.modificar(usuario.id, { activo }));
      },
    });
    if (hecho) {
      this.aviso.set(activo ? `${usuario.nombre} ya puede entrar al panel.` : `${usuario.nombre} ya no puede entrar al panel.`);
      await this.cargar();
    }
  }

  private async cargar(): Promise<void> {
    this.cargando.set(true);
    this.error.set(null);
    try {
      this.usuarios.set(await firstValueFrom(this.api.lista()));
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.cargando.set(false);
    }
  }
}
