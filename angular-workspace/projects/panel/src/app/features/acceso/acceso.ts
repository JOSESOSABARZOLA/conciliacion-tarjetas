import { LOGOTIPO } from '../../core/marco/navegacion';
import { Icono } from '../../shared/icono/icono';
import { afterNextRender, Component, computed, ElementRef, inject, input, signal, viewChild } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Router } from '@angular/router';
import { diagnosticoDe } from '../../core/http/problema';
import { Alerta } from '../../shared/alerta/alerta';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { Sesion } from '../../core/sesion/sesion';
import { SESION_VENCIDA, vueltaSegura } from '../../core/sesion/vuelta';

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
    Alerta,
    TarjetaDeDiagnostico,
  ],
  templateUrl: './acceso.html',
  styles: `
    @use 'puntos-de-corte' as pc;

    :host {
      display: flex;
      flex: 1 0 auto;
    }
    .acceso {
      display: flex;
      flex: 1;
      flex-wrap: wrap;
      background: var(--conc-fondo);
    }
    .presentacion {
      flex: 1 1 420px;
      display: flex;
      flex-direction: column;
      justify-content: space-between;
      gap: var(--conc-espacio-12);
      padding: var(--conc-espacio-12);
      background: var(--conc-marca);
      color: var(--conc-sobre-marca);
    }
    .marca {
      display: flex;
      flex-direction: column;
      gap: var(--conc-espacio-3);
    }
    .placa {
      align-self: flex-start;
      display: inline-flex;
      padding: var(--conc-espacio-2) var(--conc-espacio-4);
      border-radius: var(--conc-radio-tarjeta);
      background: var(--conc-superficie);
    }
    .placa img {
      display: block;
      width: auto;
      height: 68px;
    }
    .aplicacion {
      margin: 0;
      font-size: var(--conc-tamano-cuerpo);
      line-height: var(--conc-interlinea-cuerpo);
      font-weight: 500;
    }
    .mensaje {
      display: flex;
      flex-direction: column;
      gap: var(--conc-espacio-4);
      max-width: 460px;
    }
    .mensaje p {
      margin: 0;
      font-size: var(--conc-tamano-cuerpo);
      line-height: var(--conc-interlinea-cuerpo);
    }
    .mensaje .lema {
      font-size: var(--conc-tamano-titulo);
      line-height: var(--conc-interlinea-titulo);
      font-weight: 700;
      letter-spacing: -0.02em;
    }
    .promesas {
      display: flex;
      flex-direction: column;
      gap: var(--conc-espacio-3);
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .promesas li {
      display: flex;
      align-items: center;
      gap: var(--conc-espacio-2);
    }
    .formulario-de-acceso {
      flex: 1 1 420px;
      display: grid;
      place-items: center;
      padding: var(--conc-espacio-12) var(--conc-espacio-6);
    }
    .caja {
      display: flex;
      flex-direction: column;
      gap: var(--conc-espacio-6);
      width: 100%;
      max-width: 400px;
    }
    .titulo {
      display: flex;
      flex-direction: column;
      gap: var(--conc-espacio-1);
    }
    h1 {
      margin: 0;
      font-size: var(--conc-tamano-titulo);
      line-height: var(--conc-interlinea-titulo);
      font-weight: 700;
      letter-spacing: -0.015em;
    }
    .titulo p {
      margin: 0;
    }
    form {
      display: flex;
      flex-direction: column;
      gap: var(--conc-espacio-4);
    }
    .campo,
    .entrar {
      width: 100%;
    }
    .nota {
      display: flex;
      gap: var(--conc-espacio-2);
      margin: 0;
      padding: var(--conc-espacio-3) var(--conc-espacio-3);
      border-radius: var(--conc-radio-control);
      background: var(--conc-advertencia-contenedor);
      color: var(--conc-advertencia);
      font-size: var(--conc-tamano-ayuda);
      line-height: var(--conc-interlinea-ayuda);
    }
    .nota conc-icono {
      flex: none;
    }
    @include pc.hasta(pc.$medio) {
      .presentacion {
        gap: var(--conc-espacio-6);
        padding: var(--conc-espacio-8) var(--conc-espacio-6);
      }
      .mensaje .lema {
        font-size: var(--conc-tamano-dato);
        line-height: var(--conc-interlinea-dato);
      }
    }
  `,
})
export class Acceso {
  /** El logotipo del menú (D1 de AP-310), o nulo si no hay. */
  protected readonly logotipo = LOGOTIPO;
  private readonly sesion = inject(Sesion);
  private readonly router = inject(Router);

  /** Adónde volver al entrar (NAV-5): llega en la dirección y solo se usa si es un camino interno del panel. */
  readonly returnUrl = input<string | undefined>(undefined);
  /** `sesion-vencida` cuando se llega porque la sesión venció. */
  readonly motivo = input<string | undefined>(undefined);
  protected readonly sesionVencida = computed(() => this.motivo() === SESION_VENCIDA);

  protected readonly correo = new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.email] });
  /** El formulario reactivo: sin él, el envío sería el nativo del navegador y recargaría la página. */
  protected readonly formulario = new FormGroup({ correo: this.correo });
  protected readonly error = signal<Diagnostico | null>(null);
  private readonly campoDelCorreo = viewChild<ElementRef<HTMLInputElement>>('campoDelCorreo');

  constructor() {
    // Al abrir, el foco en el correo: es lo único que hay que escribir (UXS-01)
    afterNextRender(() => this.campoDelCorreo()?.nativeElement.focus());
  }
  protected readonly enviando = signal(false);

  protected async entrar(): Promise<void> {
    if (this.enviando()) {
      return;
    }
    if (this.correo.invalid) {
      this.correo.markAsTouched();
      return;
    }
    this.enviando.set(true);
    this.error.set(null);
    try {
      await this.sesion.iniciar(this.correo.value);
      await this.router.navigateByUrl(vueltaSegura(this.returnUrl()) ?? '/dashboard');
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.enviando.set(false);
    }
  }
}
