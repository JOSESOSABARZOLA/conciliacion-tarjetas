import { Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { RolDePersona, Usuario, UsuarioCambio, UsuarioNuevo } from '../../core/api/contrato';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico } from '../../shared/diagnostico/diagnostico';
import { Dialogo } from '../../shared/dialogo/dialogo';
import { abrirDialogo } from '../../shared/dialogo/abrir-dialogo';
import { Icono } from '../../shared/icono/icono';

/** Los roles que se pueden asignar, con su nombre en el panel (SEC-021). */
export const ROLES: readonly { valor: RolDePersona; nombre: string }[] = [
  { valor: 'ANALISTA', nombre: 'Analista' },
  { valor: 'CONTADORA', nombre: 'Contadora' },
  { valor: 'AUDITOR', nombre: 'Auditor' },
  { valor: 'ADMIN', nombre: 'Administrador' },
];

/** Qué se hace: dar de alta, cambiar los datos o dar una contraseña temporal. */
export type AccionSobreUsuario = 'nuevo' | 'editar' | 'clave';

export interface DatosDeUsuario {
  accion: AccionSobreUsuario;
  /** El usuario que se edita o al que se da la contraseña; nada al dar de alta. */
  usuario?: Usuario;
  /** Si el ambiente tiene contraseñas (OPA-093): en el perfil local no se piden. */
  conContrasena: boolean;
  longitudMinima: number;
  /** La llamada a la API; si falla, rechaza y la ventana muestra el error sin perder lo escrito. */
  guardar: (cuerpo: UsuarioNuevo | UsuarioCambio) => Promise<Usuario>;
}

const TITULOS: Record<AccionSobreUsuario, string> = {
  nuevo: 'Nuevo usuario',
  editar: 'Editar el usuario',
  clave: 'Dar una contraseña temporal',
};

/**
 * La ventana para dar de alta un usuario, cambiar sus datos o darle una contraseña temporal (SCR-020; DEC-075). La
 * contraseña temporal desbloquea la cuenta y obliga a cambiarla en el siguiente ingreso; nunca se vuelve a mostrar.
 */
@Component({
  selector: 'conc-dialogo-de-usuario',
  imports: [
    Dialogo,
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    Icono,
  ],
  template: `
    <form class="dialogo-formulario" [formGroup]="formulario" (ngSubmit)="guardar()">
      <conc-dialogo #marco [titulo]="titulo" [sobretitulo]="datos.usuario?.nombre ?? null" [ocupado]="guardando()" [error]="error()">
        @if (datos.accion !== 'clave') {
          <mat-form-field appearance="outline" class="campo" hideRequiredMarker>
            <mat-label>Nombre (obligatorio)</mat-label>
            <input matInput formControlName="nombre" maxlength="200" />
            @if (nombre.touched && nombre.invalid) {
              <mat-error><conc-icono nombre="exclamacion" />Escriba el nombre: es obligatorio.</mat-error>
            }
          </mat-form-field>
          <mat-form-field appearance="outline" class="campo" hideRequiredMarker>
            <mat-label>Correo (obligatorio)</mat-label>
            <input matInput type="email" formControlName="email" maxlength="254" />
            @if (email.touched && email.invalid) {
              <mat-error
                ><conc-icono nombre="exclamacion" />{{
                  email.hasError('required') ? 'Escriba el correo: es obligatorio.' : 'Escriba el correo completo, con su @ y su dominio.'
                }}</mat-error
              >
            }
          </mat-form-field>
          <mat-form-field appearance="outline" class="campo" hideRequiredMarker>
            <mat-label>Rol (obligatorio)</mat-label>
            <mat-select formControlName="rol">
              @for (rol of roles; track rol.valor) {
                <mat-option [value]="rol.valor">{{ rol.nombre }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <!-- Al editar no va: desactivar se confirma aparte, desde la lista (N12) -->
          @if (datos.accion === 'nuevo') {
            <mat-checkbox formControlName="activo">Activo: puede entrar al panel</mat-checkbox>
          }
        }
        @if (pideClave) {
          <mat-form-field appearance="outline" class="campo" hideRequiredMarker>
            <mat-label>Contraseña temporal (obligatoria)</mat-label>
            <input matInput type="password" autocomplete="new-password" formControlName="clave" />
            <mat-hint>Al menos {{ datos.longitudMinima }} caracteres. Désela por un canal interno: deberá cambiarla al entrar.</mat-hint>
            @if (clave.touched && clave.invalid) {
              <mat-error
                ><conc-icono nombre="exclamacion" />{{
                  clave.hasError('required') ? 'Escriba la contraseña temporal: es obligatoria.' : 'Debe tener al menos ' + datos.longitudMinima + ' caracteres.'
                }}</mat-error
              >
            }
          </mat-form-field>
          @if (datos.accion === 'clave') {
            <p>Si la cuenta está bloqueada, se desbloquea ahora.</p>
          }
        }
        <ng-container ngProjectAs="[dialogo-acciones]">
          <button mat-button type="button" [disabled]="guardando()" (click)="marco.pedirCierre()">Cancelar</button>
          <button mat-flat-button type="submit" [disabled]="guardando()" [disabledInteractive]="true">
            {{ guardando() ? 'Guardando…' : textoDeLaAccion }}
          </button>
        </ng-container>
      </conc-dialogo>
    </form>
  `,
  styles: `
    .campo {
      width: 100%;
    }
  `,
})
export class DialogoDeUsuario {
  private readonly dialogo = inject<MatDialogRef<DialogoDeUsuario, Usuario>>(MatDialogRef);
  protected readonly datos = inject<DatosDeUsuario>(MAT_DIALOG_DATA);
  protected readonly roles = ROLES;
  protected readonly titulo = TITULOS[this.datos.accion];
  protected readonly textoDeLaAccion =
    this.datos.accion === 'nuevo' ? 'Dar de alta' : this.datos.accion === 'clave' ? 'Dar la contraseña' : 'Guardar';
  /** La contraseña temporal: al dar de alta, si el ambiente tiene contraseñas, y al darla. */
  protected readonly pideClave = this.datos.conContrasena && this.datos.accion !== 'editar';

  protected readonly nombre = new FormControl(this.datos.usuario?.nombre ?? '', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(200)],
  });
  protected readonly email = new FormControl(this.datos.usuario?.email ?? '', {
    nonNullable: true,
    validators: [Validators.required, Validators.email],
  });
  protected readonly rol = new FormControl<RolDePersona>(this.datos.usuario?.rol ?? 'ANALISTA', { nonNullable: true });
  protected readonly activo = new FormControl(this.datos.usuario?.activo ?? true, { nonNullable: true });
  protected readonly clave = new FormControl('', {
    nonNullable: true,
    validators: this.pideClave ? [Validators.required, Validators.minLength(this.datos.longitudMinima)] : [],
  });
  protected readonly formulario = new FormGroup({
    nombre: this.nombre,
    email: this.email,
    rol: this.rol,
    activo: this.activo,
    clave: this.clave,
  });
  protected readonly guardando = signal(false);
  protected readonly error = signal<Diagnostico | null>(null);

  protected async guardar(): Promise<void> {
    if (this.guardando()) {
      return;
    }
    const campos = this.datos.accion === 'clave' ? [this.clave] : [this.nombre, this.email, this.rol, this.activo, this.clave];
    if (campos.some((campo) => campo.invalid)) {
      campos.forEach((campo) => campo.markAsTouched());
      return;
    }
    this.guardando.set(true);
    this.error.set(null);
    try {
      this.dialogo.close(await this.datos.guardar(this.cuerpo()));
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.guardando.set(false);
    }
  }

  /** Lo que va a la API: al editar, solo lo que cambió. */
  private cuerpo(): UsuarioNuevo | UsuarioCambio {
    const clave = this.pideClave ? { claveTemporal: this.clave.value } : {};
    if (this.datos.accion === 'clave') {
      return clave;
    }
    const datos = { nombre: this.nombre.value.trim(), email: this.email.value.trim(), rol: this.rol.value, activo: this.activo.value };
    const antes = this.datos.usuario;
    if (this.datos.accion === 'nuevo' || !antes) {
      return { ...datos, ...clave };
    }
    const cambio: UsuarioCambio = {};
    if (datos.nombre !== antes.nombre) cambio.nombre = datos.nombre;
    if (datos.email.toLowerCase() !== antes.email) cambio.email = datos.email;
    if (datos.rol !== antes.rol) cambio.rol = datos.rol;
    return cambio;
  }
}

/** Abre la ventana y espera: el usuario guardado, o `null` si se canceló. */
export async function abrirDialogoDeUsuario(dialogo: MatDialog, datos: DatosDeUsuario): Promise<Usuario | null> {
  const respuesta = await abrirDialogo<DialogoDeUsuario, DatosDeUsuario, Usuario>(dialogo, DialogoDeUsuario, 'mediano', datos);
  return respuesta ?? null;
}
