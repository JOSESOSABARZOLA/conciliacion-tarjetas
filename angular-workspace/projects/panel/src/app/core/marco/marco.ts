import { BreakpointObserver } from '@angular/cdk/layout';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatSidenavModule } from '@angular/material/sidenav';
import { MatToolbarModule } from '@angular/material/toolbar';
import { Router, RouterLink, RouterLinkActive } from '@angular/router';
import { map } from 'rxjs';
import { Icono } from '../../shared/icono/icono';
import { Sesion } from '../sesion/sesion';
import { Migas } from './migas';
import { MENU, NOMBRE_DEL_ROL } from './navegacion';

/** Por debajo de este ancho, el menú se superpone al contenido y empieza cerrado. */
const PANTALLA_ESTRECHA = '(max-width: 60rem)';

/**
 * CUI-01: el marco de toda pantalla. La barra con el nombre de la aplicación, el usuario y su rol; el menú lateral por
 * módulo según el rol, plegable; las migas de pan (CUI-33) y el contenido. Sin sesión, solo la barra.
 */
@Component({
  selector: 'conc-marco',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, RouterLinkActive, MatToolbarModule, MatButtonModule, MatSidenavModule, Icono, Migas],
  templateUrl: './marco.html',
  styleUrl: './marco.scss',
})
export class Marco {
  protected readonly sesion = inject(Sesion);
  private readonly router = inject(Router);

  protected readonly estrecha = toSignal(
    inject(BreakpointObserver)
      .observe(PANTALLA_ESTRECHA)
      .pipe(map((estado) => estado.matches)),
    { initialValue: false },
  );
  /** Lo que eligió la persona; en pantalla estrecha, el menú empieza cerrado. */
  private readonly elegido = signal<boolean | null>(null);
  protected readonly abierto = computed(() => this.elegido() ?? !this.estrecha());

  protected readonly grupos = computed(() => {
    const usuario = this.sesion.usuario();
    if (!usuario) {
      return [];
    }
    return MENU.map((grupo) => ({
      ...grupo,
      enlaces: grupo.enlaces.filter((enlace) => !enlace.roles || enlace.roles.includes(usuario.rol)),
    })).filter((grupo) => grupo.enlaces.length > 0);
  });

  protected nombreDelRol(rol: string): string {
    return NOMBRE_DEL_ROL[rol] ?? rol;
  }

  protected alternar(): void {
    this.elegido.set(!this.abierto());
  }

  /** Escape o un clic fuera cierran el menú superpuesto: se recuerda. */
  protected sincronizar(abierto: boolean): void {
    if (abierto !== this.abierto()) {
      this.elegido.set(abierto);
    }
  }

  /** En pantalla estrecha, elegir una pantalla cierra el menú, que tapa el contenido. */
  protected alElegir(): void {
    if (this.estrecha()) {
      this.elegido.set(false);
    }
  }

  protected async salir(): Promise<void> {
    await this.sesion.cerrar();
    this.elegido.set(null);
    await this.router.navigateByUrl('/acceso');
  }
}
