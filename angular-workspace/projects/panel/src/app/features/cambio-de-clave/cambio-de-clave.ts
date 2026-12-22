import { afterNextRender, Component, computed, ElementRef, inject, input, signal, viewChild } from '@angular/core';
import { AbstractControl, FormControl, FormGroup, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { diagnosticoDe } from '../../core/http/problema';
import { Sesion } from '../../core/sesion/sesion';
import { vueltaSegura } from '../../core/sesion/vuelta';
import { Alerta } from '../../shared/alerta/alerta';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { Icono } from '../../shared/icono/icono';

/** La confirmación repite la nueva; en el campo de la confirmación, para que su error se vea junto a él. */
function igualA(nueva: AbstractControl<string>): (confirmacion: AbstractControl<string>) => ValidationErrors | null {
  return (confirmacion) => (confirmacion.value && confirmacion.value !== nueva.value ? { distintas: true } : null);
}

/**
 * Cambiar la propia contraseña (OPA-094; DEC-075). Obligatorio en el primer ingreso y tras una contraseña temporal: hasta
 * hacerlo, el servidor no deja hacer nada más (`CLAVE_POR_CAMBIAR`). También se llega desde la barra superior.
 */
@Component({
  selector: 'conc-cambio-de-clave',
  imports: [ReactiveFormsModule, MatFormFieldModule, MatInputModule, MatButtonModule, Alerta, Icono, TarjetaDeDiagnostico],
  template: `
    <section class="cambio" aria-labelledby="titulo-cambio">
      <div class="caja">
        <div class="titulo">
          <h1 id="titulo-cambio">Cambiar la contraseña</h1>
          @if (obligatorio()) {
            <p class="texto-secundario">Antes de seguir, elija una contraseña propia en lugar de la temporal.</p>
          } @else {
            <p class="texto-secundario">Escriba la actual y elija una nueva.</p>
          }
        </div>
        @if (listo()) {
          <conc-alerta papel="exito" anunciar="estado" variante="linea">Su contraseña se cambió.</conc-alerta>
        }
        <form [formGroup]="formulario" (ngSubmit)="cambiar()">
          <mat-form-field appearance="outline" subscriptSizing="dynamic" class="campo" hideRequiredMarker>
            <mat-label>{{ obligatorio() ? 'Contraseña temporal' : 'Contraseña actual' }} (obligatoria)</mat-label>
            <input #campoActual matInput type="password" autocomplete="current-password" formControlName="actual" />
            @if (actual.touched && actual.invalid) {
              <mat-error><conc-icono nombre="exclamacion" />Escriba la contraseña actual: es obligatoria.</mat-error>
            }
          </mat-form-field>
          <mat-form-field appearance="outline" subscriptSizing="dynamic" class="campo" hideRequiredMarker>
            <mat-label>Contraseña nueva (obligatoria)</mat-label>
            <input matInput type="password" autocomplete="new-password" formControlName="nueva" />
            <mat-hint>Al menos {{ longitud() }} caracteres, distinta de la actual.</mat-hint>
            @if (nueva.touched && nueva.invalid) {
              <mat-error
                ><conc-icono nombre="exclamacion" />{{
                  nueva.hasError('required') ? 'Escriba la contraseña nueva: es obligatoria.' : 'Debe tener al menos ' + longitud() + ' caracteres.'
                }}</mat-error
              >
            }
          </mat-form-field>
          <mat-form-field appearance="outline" subscriptSizing="dynamic" class="campo" hideRequiredMarker>
            <mat-label>Repita la contraseña nueva (obligatoria)</mat-label>
            <input matInput type="password" autocomplete="new-password" formControlName="confirmacion" />
            @if (confirmacion.touched && confirmacion.invalid) {
              <mat-error
                ><conc-icono nombre="exclamacion" />{{
                  confirmacion.hasError('required') ? 'Repita la contraseña nueva: es obligatoria.' : 'No coincide con la contraseña nueva.'
                }}</mat-error
              >
            }
          </mat-form-field>
          @if (error(); as diagnostico) {
            <conc-diagnostico [diagnostico]="diagnostico" />
          }
          <div class="acciones">
            @if (obligatorio()) {
              <button mat-button type="button" [disabled]="enviando()" (click)="salir()">Salir</button>
            } @else {
              <button mat-button type="button" [disabled]="enviando()" (click)="volver()">Cancelar</button>
            }
            <button mat-flat-button type="submit" [disabled]="enviando()" [disabledInteractive]="true">
              {{ enviando() ? 'Cambiando…' : 'Cambiar la contraseña' }}
            </button>
          </div>
        </form>
      </div>
    </section>
  `,
  styles: `
    :host {
      display: flex;
      flex: 1 0 auto;
    }
    .cambio {
      flex: 1;
      display: grid;
      place-items: center;
      padding: var(--conc-espacio-12) var(--conc-espacio-6);
      background: var(--conc-fondo);
    }
    .caja {
      display: flex;
      flex-direction: column;
      gap: var(--conc-espacio-6);
      width: 100%;
      max-width: 400px;
    }
    .titulo h1 {
      margin: 0 0 var(--conc-espacio-2);
    }
    .titulo p {
      margin: 0;
    }
    form {
      display: flex;
      flex-direction: column;
      gap: var(--conc-espacio-4);
    }
    .acciones {
      display: flex;
      justify-content: flex-end;
      gap: var(--conc-espacio-3);
    }
  `,
})
export class CambioDeClave {
  private readonly sesion = inject(Sesion);
  private readonly router = inject(Router);

  /** Adónde ir después (NAV-5): solo un camino interno del panel. */
  readonly returnUrl = input<string | undefined>(undefined);

  /** En el primer ingreso o tras una contraseña temporal: sin cambiarla no se puede seguir. */
  protected readonly obligatorio = computed(() => this.sesion.usuario()?.cambiarClave === true);
  protected readonly longitud = computed(() => this.sesion.modo()?.claveLongitudMinima ?? 8);

  protected readonly actual = new FormControl('', { nonNullable: true, validators: [Validators.required] });
  protected readonly nueva = new FormControl('', { nonNullable: true, validators: [Validators.required] });
  protected readonly confirmacion = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, igualA(this.nueva)],
  });
  protected readonly formulario = new FormGroup({ actual: this.actual, nueva: this.nueva, confirmacion: this.confirmacion });
  protected readonly enviando = signal(false);
  protected readonly listo = signal(false);
  protected readonly error = signal<Diagnostico | null>(null);
  private readonly campoActual = viewChild<ElementRef<HTMLInputElement>>('campoActual');

  constructor() {
    afterNextRender(() => this.campoActual()?.nativeElement.focus());
    // Si cambia la nueva, se vuelve a comprobar la confirmación
    this.nueva.valueChanges.pipe(takeUntilDestroyed()).subscribe(() => this.confirmacion.updateValueAndValidity());
    void this.sesion.cargarModo().then(() => {
      this.nueva.setValidators([Validators.required, Validators.minLength(this.longitud())]);
      this.nueva.updateValueAndValidity();
    });
  }

  protected async cambiar(): Promise<void> {
    if (this.enviando()) {
      return;
    }
    if (this.formulario.invalid) {
      this.formulario.markAllAsTouched();
      return;
    }
    this.enviando.set(true);
    this.error.set(null);
    try {
      await this.sesion.cambiarClave(this.actual.value, this.nueva.value);
      this.listo.set(true);
      this.formulario.reset();
      await this.router.navigateByUrl(vueltaSegura(this.returnUrl()) ?? '/dashboard');
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.enviando.set(false);
    }
  }

  protected volver(): void {
    void this.router.navigateByUrl(vueltaSegura(this.returnUrl()) ?? '/dashboard');
  }

  protected async salir(): Promise<void> {
    await this.sesion.cerrar();
    await this.router.navigateByUrl('/acceso');
  }
}
