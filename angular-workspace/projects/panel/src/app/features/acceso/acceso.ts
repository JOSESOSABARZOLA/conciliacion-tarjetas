import { Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Router } from '@angular/router';
import { mensajeDeError } from '../../core/http/problema';
import { Sesion } from '../../core/sesion/sesion';

/** El acceso de prueba: solo en el ambiente local y con datos sintéticos (AP-192). */
@Component({
  selector: 'conc-acceso',
  imports: [
    ReactiveFormsModule,
    MatCardModule,
    MatFormFieldModule,
    MatInputModule,
    MatButtonModule,
  ],
  templateUrl: './acceso.html',
})
export class Acceso {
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
