import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRouteSnapshot, NavigationEnd, Router, RouterLink } from '@angular/router';
import { filter, map, startWith, tap } from 'rxjs';
import { formatearRangoDeFechas } from '../../shared/formato/formatos';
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
    @if (migas().length > 0) {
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
      gap: 6px;
      margin: 0 0 12px;
      padding: 0;
      list-style: none;
      font-size: 0.8125rem;
      line-height: 1.125rem;
      color: var(--conc-texto-secundario);
    }
    .migas li + li::before {
      content: '/';
      margin-right: 6px;
      color: var(--conc-borde-control);
    }
    .migas a {
      color: var(--conc-texto-secundario);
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
  const esElCorte = ruta.routeConfig?.path === 'cortes/:corteId';
  const migas: Miga[] = [
    { texto: 'Inicio', ruta: ['/dashboard'] },
    { texto: corteId && corte ? corte.liquidador : modulo, ruta: null },
  ];
  if (corteId) {
    const nombreDelCorte = corte
      ? `Corte del ${formatearRangoDeFechas(corte.fechaDesde, corte.fechaHasta)}`
      : `Corte ${corteId}`;
    migas.push({ texto: nombreDelCorte, ruta: esElCorte ? null : ['/cortes', corteId] });
    if (esElCorte) {
      return migas;
    }
  }
  migas.push({ texto: ruta.title ?? '', ruta: null });
  return migas;
}
