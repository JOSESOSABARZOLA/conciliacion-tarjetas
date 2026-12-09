import { LOGOTIPO } from '../../core/marco/navegacion';
import { Icono } from '../../shared/icono/icono';
import { Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Router } from '@angular/router';
import { mensajeDeError } from '../../core/http/problema';
import { Sesion } from '../../core/sesion/sesion';

/**
 * El acceso de prueba: solo en el ambiente local y con datos sintéticos (AP-192). La presentación a la izquierda y el
 * formulario a la derecha (rediseño, plan §7), sin contraseña: el acceso de prueba no la tiene (C11).
 */
@Component({
  selector: 'conc-acceso',
  imports: [
    ReactiveFormsModule,
    MatFormFieldModule,
    MatInputModule,
    MatButtonModule,
    Icono,
  ],
  templateUrl: './acceso.html',
  styles: `
    .acceso {
      display: grid;
      grid-template-columns: minmax(0, 1fr);
      gap: 24px;
      align-items: center;
      max-width: 1040px;
      margin: 24px auto 0;
    }
    @media (min-width: 900px) {
      .acceso {
        grid-template-columns: minmax(0, 1fr) minmax(20rem, 26rem);
        gap: 48px;
        margin-top: 48px;
      }
    }
    .placa {
      display: inline-flex;
      padding: 8px 12px;
      border: 1px solid var(--conc-borde);
      border-radius: 8px;
      background: var(--conc-superficie);
    }
    .placa img {
      display: block;
      width: auto;
      height: 40px;
    }
    h1 {
      margin: 16px 0 8px;
      font-size: 28px;
      line-height: 36px;
      font-weight: 700;
    }
    .lema {
      margin: 0 0 8px;
      font-size: 16px;
      line-height: 24px;
      font-weight: 600;
    }
    .presentacion p {
      color: var(--conc-texto-secundario);
    }
    .promesas {
      display: grid;
      gap: 8px;
      margin: 16px 0 0;
      padding: 0;
      list-style: none;
    }
    .promesas li {
      display: flex;
      align-items: center;
      gap: 8px;
    }
    .promesas conc-icono {
      color: var(--conc-marca);
    }
    h2 {
      margin: 0 0 4px;
      font-size: 20px;
      line-height: 28px;
      font-weight: 700;
    }
    form {
      display: grid;
      gap: 8px;
      margin-top: 16px;
    }
    .campo {
      width: 100%;
    }
    .entrar {
      width: 100%;
    }
  `,
})
export class Acceso {
  /** El logotipo del menú (D1 de AP-310), o nulo si no hay. */
  protected readonly logotipo = LOGOTIPO;
  private readonly sesion = inject(Sesion);
  private readonly router = inject(Router);

  protected readonly correo = new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.email] });
  /** El formulario reactivo: sin él, el envío sería el nativo del navegador y recargaría la página. */
  protected readonly formulario = new FormGroup({ correo: this.correo });
  protected readonly error = signal<string | null>(null);
  protected readonly enviando = signal(false);

  protected async entrar(): Promise<void> {
    if (this.correo.invalid) {
      this.correo.markAsTouched();
      return;
    }
    this.enviando.set(true);
    this.error.set(null);
    try {
      await this.sesion.iniciar(this.correo.value);
      await this.router.navigateByUrl('/dashboard');
    } catch (error) {
      this.error.set(mensajeDeError(error));
    } finally {
      this.enviando.set(false);
    }
  }
}
