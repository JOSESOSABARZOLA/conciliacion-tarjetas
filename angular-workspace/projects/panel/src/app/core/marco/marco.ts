import { BreakpointObserver } from '@angular/cdk/layout';
import { ChangeDetectionStrategy, Component, computed, effect, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatSidenavModule } from '@angular/material/sidenav';
import { ActivatedRouteSnapshot, NavigationEnd, Router, RouterLink } from '@angular/router';
import { filter, map, startWith } from 'rxjs';
import { Icono } from '../../shared/icono/icono';
import { Sesion } from '../sesion/sesion';
import { CorteReciente } from './corte-reciente';
import { Migas } from './migas';
import { destinoDe, estaActivo, LOGOTIPO, MENU, NOMBRE_DEL_ROL } from './navegacion';
import { hasta, PUNTOS_DE_CORTE } from '../../shared/medidas/medidas';

/** Por debajo de 720 px, el menú se superpone al contenido y empieza cerrado (plan del rediseño §5). */
const PANTALLA_ESTRECHA = hasta(PUNTOS_DE_CORTE.medio);

/** Lo que el marco necesita de la pantalla abierta: su camino, el corte, si es de un corte, y si lleva panel lateral. */
interface PantallaDelMarco {
  camino: string;
  corteId: string | null;
  conPanel: boolean;
  /** Pantalla de datos, con tablas anchas: 1600 px (plan de la iteración 2, 1.7). */
  datos: boolean;
  /** Sin la caja del contenido ni migas: el acceso, a todo el ancho como en el prototipo (AP-313). */
  completa: boolean;
}

/**
 * CUI-01: el marco de toda pantalla, como el del prototipo del rediseño (AP-310, AP-313). El menú lateral azul con el
 * logotipo y las entradas según el rol, las de un corte siempre a la vista; la barra superior con el usuario, su rol y
 * el botón de salir; las migas de pan (CUI-33) y el contenido. Sin sesión, solo el contenido.
 */
@Component({
  selector: 'conc-marco',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, MatButtonModule, MatSidenavModule, Icono, Migas],
  templateUrl: './marco.html',
  styleUrl: './marco.scss',
})
export class Marco {
  protected readonly sesion = inject(Sesion);
  private readonly router = inject(Router);
  private readonly corteReciente = inject(CorteReciente);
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
      map(() => pantallaDelMarco(this.router.routerState.snapshot.root, this.router.url)),
    ),
    { initialValue: { camino: '', corteId: null, conPanel: false, datos: false, completa: false } as PantallaDelMarco },
  );
  protected readonly conPanel = computed(() => this.pantalla().conPanel);
  protected readonly datos = computed(() => this.pantalla().datos);
  protected readonly completa = computed(() => this.pantalla().completa);

  constructor() {
    effect(() => {
      const corteId = this.pantalla().corteId;
      if (corteId) {
        this.corteReciente.recordar(corteId);
      }
    });
  }

  /** Los grupos del menú con lo que el rol puede abrir, adónde lleva cada entrada y cuál es la de la pantalla abierta. */
  protected readonly grupos = computed(() => {
    const usuario = this.sesion.usuario();
    if (!usuario) {
      return [];
    }
    const { camino } = this.pantalla();
    const corteId = this.pantalla().corteId ?? this.corteReciente.corteId();
    return MENU.map((grupo) => ({
      nombre: grupo.nombre,
      enlaces: grupo.enlaces
        .filter((enlace) => !enlace.roles || enlace.roles.includes(usuario.rol))
        .map((enlace) => {
          const destino = destinoDe(enlace, corteId);
          return {
            texto: enlace.texto,
            icono: enlace.icono,
            destino: destino.ruta,
            parametros: destino.parametros,
            activo: estaActivo(enlace, camino),
            sinCorte: enlace.pantalla !== undefined && corteId === null,
          };
        }),
    })).filter((grupo) => grupo.enlaces.length > 0);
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
    this.corteReciente.olvidar();
    this.elegido.set(null);
    await this.router.navigateByUrl('/acceso');
  }
}

/**
 * El camino sin parámetros, el corte y el ancho de la pantalla más interna de la ruta (`data.conPanel`: lleva panel
 * lateral, 1320 px; `data.datos`: tablas anchas, 1600 px, aunque lleve panel).
 */
function pantallaDelMarco(raiz: ActivatedRouteSnapshot, url: string): PantallaDelMarco {
  let ruta = raiz;
  while (ruta.firstChild) {
    ruta = ruta.firstChild;
  }
  return {
    camino: url.split(/[?#]/)[0],
    corteId: ruta.paramMap.get('corteId'),
    conPanel: ruta.data['conPanel'] === true,
    datos: ruta.data['datos'] === true,
    completa: ruta.data['pantallaCompleta'] === true,
  };
}
