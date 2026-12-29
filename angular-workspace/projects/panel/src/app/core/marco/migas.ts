import { BreakpointObserver } from '@angular/cdk/layout';
import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRouteSnapshot, NavigationEnd, Router, RouterLink } from '@angular/router';
import { filter, map, startWith, tap } from 'rxjs';
import { nombreDelCorte } from '../../shared/formato/formatos';
import { hasta, PUNTOS_DE_CORTE } from '../../shared/medidas/medidas';
import { CorteConocido, CortesConocidos } from './cortes-conocidos';

/** Un nivel de las migas: con ruta, se puede volver a él. */
export interface Miga {
  texto: string;
  ruta: (string | number)[] | null;
}


/**
 * CUI-33: dónde se está y cómo volver. Sale de la ruta: el módulo (`data.modulo`), el corte si la pantalla es de un
 * corte, y el título de la pantalla. En una pantalla de un corte, el módulo se cambia por el liquidador y el número del
 * corte por sus fechas en cuanto llegan del backend (OPA-021); mientras tanto, o si no llegan, se queda el número
 * (AP-301, bloque 3). No se muestra en el tablero ni en las pantallas sin módulo, como el acceso.
 */
@Component({
  selector: 'conc-migas',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  template: `
    @if (estrecha()) {
      <!-- En pantalla estrecha, solo «Volver» al nivel anterior (UXC-13; RESPONSIVE_DESIGN §2) -->
      @if (volverA(); as anterior) {
        <nav class="migas" aria-label="Migas de pan">
          <a class="volver pulsable" [routerLink]="anterior.ruta">‹ Volver a {{ anterior.texto }}</a>
        </nav>
      }
    } @else if (migas().length > 0) {
      <nav class="migas" aria-label="Migas de pan">
        <ol>
          @for (miga of migas(); track $index; let ultima = $last) {
            <li>
              @if (miga.ruta && !ultima) {
                <a [routerLink]="miga.ruta">{{ miga.texto }}</a>
              } @else {
                <span [attr.aria-current]="ultima ? 'page' : null">{{ miga.texto }}</span>
              }
            </li>
          }
        </ol>
      </nav>
    }
  `,
  styles: `
    .migas ol {
      display: flex;
      flex-wrap: wrap;
      gap: var(--conc-espacio-1);
      margin: 0 0 var(--conc-espacio-3);
      padding: 0;
      list-style: none;
      font-size: var(--conc-tamano-ayuda);
      line-height: var(--conc-interlinea-ayuda);
      color: var(--conc-texto-secundario);
    }
    .migas li + li::before {
      /* El separador es decorativo: el lector de pantalla no lo lee */
      content: '›' / '';
      margin-right: var(--conc-espacio-1);
      color: var(--conc-borde-control);
    }
    .migas a {
      color: var(--conc-texto-secundario);
    }
    .migas .volver {
      display: inline-block;
      margin: 0 0 var(--conc-espacio-3);
      font-size: var(--conc-tamano-ayuda);
      line-height: var(--conc-interlinea-ayuda);
    }
    .migas a:hover {
      color: var(--conc-marca-intenso);
    }
  `,
})
export class Migas {
  private readonly router = inject(Router);
  private readonly cortes = inject(CortesConocidos);

  private readonly pantalla = toSignal(
    this.router.events.pipe(
      filter((evento) => evento instanceof NavigationEnd),
      startWith(null),
      map(() => pantallaDe(this.router.routerState.snapshot.root)),
      tap((pantalla) => {
        const corteId = pantalla.paramMap.get('corteId');
        if (corteId) {
          this.cortes.pedir(corteId);
        }
      }),
    ),
    { initialValue: null },
  );

  protected readonly estrecha = toSignal(
    inject(BreakpointObserver)
      .observe(hasta(PUNTOS_DE_CORTE.medio))
      .pipe(map((estado) => estado.matches)),
    { initialValue: false },
  );

  /** El nivel anterior con ruta: adónde lleva «Volver» en pantalla estrecha. */
  protected readonly volverA = computed(() => {
    const conRuta = this.migas().filter((miga, i, todas) => miga.ruta !== null && i < todas.length - 1);
    return conRuta.at(-1) ?? null;
  });

  protected readonly migas = computed(() => {
    const pantalla = this.pantalla();
    if (!pantalla) {
      return [];
    }
    const corteId = pantalla.paramMap.get('corteId');
    return migasDe(pantalla, this.cortes.delCorte(corteId));
  });
}

/** La pantalla más interna de la ruta. */
function pantallaDe(raiz: ActivatedRouteSnapshot): ActivatedRouteSnapshot {
  let ruta = raiz;
  while (ruta.firstChild) {
    ruta = ruta.firstChild;
  }
  return ruta;
}

/** Las migas de la pantalla más interna de la ruta, con el liquidador y las fechas del corte si ya se conocen. */
export function migasDe(raiz: ActivatedRouteSnapshot, corte?: CorteConocido): Miga[] {
  const ruta = pantallaDe(raiz);
  const modulo = ruta.data['modulo'] as string | undefined;
  if (!modulo) {
    return [];
  }
  const corteId = ruta.paramMap.get('corteId');
  const esElCorte = ruta.routeConfig?.path === 'cortes/:corteId' || ruta.data['esElCorte'] === true;
  const pantalla: Miga = { texto: ruta.title ?? '', ruta: null };
  if (!corteId) {
    return [{ texto: 'Resumen', ruta: ['/dashboard'] }, { texto: modulo, ruta: null }, pantalla];
  }
  // Cortes › Liquidador · periodo › Pestaña (DESIGN.md, Migas), con las fechas de sus vales, no la semana calculada (AP-442)
  const nombre = corte ? `${corte.liquidador} · ${nombreDelCorte(corte).toLowerCase()}` : `Corte ${corteId}`;
  const cortes: Miga = { texto: 'Cortes', ruta: ['/cortes'] };
  return esElCorte
    ? [cortes, { texto: nombre, ruta: null }]
    : [cortes, { texto: nombre, ruta: ['/cortes', corteId] }, pantalla];
}
