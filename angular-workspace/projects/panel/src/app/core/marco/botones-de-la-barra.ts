import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatTooltip } from '@angular/material/tooltip';
import { Router } from '@angular/router';
import { Icono } from '../../shared/icono/icono';
import { AvisoDeSesion } from '../sesion/aviso-de-sesion';
import { Sesion } from '../sesion/sesion';
import { PARAMETRO_VUELTA } from '../sesion/vuelta';
import { CorteReciente } from './corte-reciente';

/**
 * Los botones de la cuenta en la barra superior, solo con icono y con su tooltip (N05). El marco los carga aparte, como
 * las pantallas: el tooltip de Material llevaría 69 kB a la carga inicial.
 */
@Component({
  selector: 'conc-botones-de-la-barra',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatButtonModule, MatTooltip, Icono],
  template: `
    @if (conContrasena()) {
      <button mat-icon-button type="button" aria-label="Cambiar la contraseña" matTooltip="Cambiar la contraseña" (click)="cambiarClave()">
        <conc-icono nombre="candado" />
      </button>
    }
    <button mat-icon-button type="button" class="salir" aria-label="Salir" matTooltip="Salir" (click)="salir()">
      <conc-icono nombre="salir" />
    </button>
  `,
  styles: `
    :host {
      display: flex;
      gap: var(--conc-espacio-3);
    }
    .salir {
      color: var(--conc-neutro);
    }
  `,
})
export class BotonesDeLaBarra {
  private readonly sesion = inject(Sesion);
  private readonly router = inject(Router);
  private readonly corteReciente = inject(CorteReciente);
  private readonly avisoDeSesion = inject(AvisoDeSesion);

  /** Con contraseñas (fuera del perfil local; DEC-075), la barra ofrece cambiarla. */
  protected readonly conContrasena = computed(() => this.sesion.modo()?.modo === 'CONTRASENA');

  /** A cambiar la propia contraseña, volviendo después a la pantalla en que se estaba (OPA-094). */
  protected cambiarClave(): void {
    void this.router.navigate(['/cambiar-clave'], { queryParams: { [PARAMETRO_VUELTA]: this.router.url } });
  }

  protected async salir(): Promise<void> {
    await this.sesion.cerrar();
    this.corteReciente.olvidar();
    this.avisoDeSesion.anunciarCierre();
    await this.router.navigateByUrl('/acceso');
  }
}
