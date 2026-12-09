import { BreakpointObserver } from '@angular/cdk/layout';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatSidenavModule } from '@angular/material/sidenav';
import { ActivatedRouteSnapshot, NavigationEnd, Router, RouterLink, RouterLinkActive } from '@angular/router';
import { filter, map, startWith } from 'rxjs';
import { Icono } from '../../shared/icono/icono';
import { Sesion } from '../sesion/sesion';
import { Migas } from './migas';
import { GrupoDelMenu, grupoDelCorte, LOGOTIPO, MENU, NOMBRE_DEL_ROL } from './navegacion';

/** Por debajo de 720 px, el menú se superpone al contenido y empieza cerrado (plan del rediseño §5). */
const PANTALLA_ESTRECHA = '(max-width: 719.98px)';

/** Lo que el marco necesita de la pantalla abierta: el corte, si es de un corte, y si lleva panel lateral. */
interface PantallaDelMarco {
  corteId: string | null;
  conPanel: boolean;
}

/**
 * CUI-01: el marco de toda pantalla (rediseño, AP-310). El menú lateral azul con el logotipo, los módulos según el rol
 * y, en las pantallas de un corte, el grupo «Este corte»; la barra superior con el usuario, su rol y «Salir»; las migas
 * de pan (CUI-33) y el contenido. Sin sesión, solo el contenido.
 */
@Component({
  selector: 'conc-marco',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, RouterLinkActive, MatButtonModule, MatSidenavModule, Icono, Migas],
  templateUrl: './marco.html',
  styleUrl: './marco.scss',
})
export class Marco {
  protected readonly sesion = inject(Sesion);
  private readonly router = inject(Router);
  protected readonly logotipo = LOGOTIPO;

  protected readonly estrecha = toSignal(
    inject(BreakpointObserver)
      .observe(PANTALLA_ESTRECHA)
      .pipe(map((estado) => estado.matches)),
    { initialValue: false },
  );
  /** Lo que eligió la persona en pantalla estrecha, donde el menú empieza cerrado; en pantalla ancha, siempre abierto. */
  private readonly elegido = signal<boolean | null>(null);
  protected readonly abierto = computed(() => (this.estrecha() ? (this.elegido() ?? false) : true));

  private readonly pantalla = toSignal(
    this.router.events.pipe(
      filter((evento) => evento instanceof NavigationEnd),
      startWith(null),
      map(() => pantallaDelMarco(this.router.routerState.snapshot.root)),
    ),
    { initialValue: { corteId: null, conPanel: false } as PantallaDelMarco },
  );
  protected readonly conPanel = computed(() => this.pantalla().conPanel);

  protected readonly grupos = computed(() => {
    const usuario = this.sesion.usuario();
    if (!usuario) {
      return [];
    }
    const corteId = this.pantalla().corteId;
    const menu: GrupoDelMenu[] = corteId ? [...MENU.slice(0, 3), grupoDelCorte(corteId), ...MENU.slice(3)] : MENU;
    return menu
      .map((grupo) => ({
        ...grupo,
        enlaces: grupo.enlaces.filter((enlace) => !enlace.roles || enlace.roles.includes(usuario.rol)),
      }))
      .filter((grupo) => grupo.enlaces.length > 0);
  });

  /** Las iniciales del nombre, para el círculo de la barra; el nombre completo va a su lado. */
  protected readonly iniciales = computed(() =>
    (this.sesion.usuario()?.nombre ?? '')
      .split(/\s+/)
      .filter((parte) => parte.length > 0)
      .slice(0, 2)
      .map((parte) => parte[0].toUpperCase())
      .join(''),
  );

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

/** El corte y el ancho de la pantalla más interna de la ruta (`data.conPanel`: lleva panel lateral, 1320 px). */
function pantallaDelMarco(raiz: ActivatedRouteSnapshot): PantallaDelMarco {
  let ruta = raiz;
  while (ruta.firstChild) {
    ruta = ruta.firstChild;
  }
  return { corteId: ruta.paramMap.get('corteId'), conPanel: ruta.data['conPanel'] === true };
}
