import { ChangeDetectionStrategy, Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRouteSnapshot, NavigationEnd, Router, RouterLink } from '@angular/router';
import { catchError, filter, forkJoin, map, Observable, of, shareReplay, startWith, tap } from 'rxjs';
import { formatearFecha } from '../../shared/formato/formatos';
import { BancosApi } from '../api/bancos-api';
import { Banco } from '../api/contrato';
import { CortesApi } from '../api/cortes-api';

/** Un nivel de las migas: con ruta, se puede volver a él. */
export interface Miga {
  texto: string;
  ruta: (string | number)[] | null;
}

/** Lo que las migas dicen de un corte: su liquidador y sus fechas (SPEC, «Inicio > [Liquidador] > Corte [fecha]»). */
export interface CorteDeLasMigas {
  liquidador: string;
  fechaDesde: string;
  fechaHasta: string;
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
      font-size: 13px;
      line-height: 18px;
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
  private readonly cortesApi = inject(CortesApi);
  private readonly bancosApi = inject(BancosApi);
  private readonly destroyRef = inject(DestroyRef);

  /** Los cortes ya resueltos, por su número: sus fechas y su liquidador no cambian, así que se piden una vez. */
  private readonly cortes = signal<ReadonlyMap<string, CorteDeLasMigas>>(new Map());
  private readonly pedidos = new Set<string>();
  private bancos: Observable<Banco[]> | null = null;

  private readonly pantalla = toSignal(
    this.router.events.pipe(
      filter((evento) => evento instanceof NavigationEnd),
      startWith(null),
      map(() => pantallaDe(this.router.routerState.snapshot.root)),
      tap((pantalla) => {
        const corteId = pantalla.paramMap.get('corteId');
        if (corteId) {
          this.pedirCorte(corteId);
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
    return migasDe(pantalla, corteId ? this.cortes().get(corteId) : undefined);
  });

  private pedirCorte(corteId: string): void {
    if (this.pedidos.has(corteId)) {
      return;
    }
    this.pedidos.add(corteId);
    this.bancos ??= this.bancosApi.todos().pipe(shareReplay(1));
    forkJoin([this.cortesApi.detalle(Number(corteId)), this.bancos])
      .pipe(
        map(([corte, bancos]) => ({
          liquidador: bancos.find((banco) => banco.id === corte.bancoId)?.nombre ?? `Liquidador ${corte.bancoId}`,
          fechaDesde: corte.fechaDesde,
          fechaHasta: corte.fechaHasta,
        })),
        catchError(() => {
          this.pedidos.delete(corteId);
          return of(null);
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((corte) => {
        if (corte) {
          this.cortes.update((cortes) => new Map(cortes).set(corteId, corte));
        }
      });
  }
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
export function migasDe(raiz: ActivatedRouteSnapshot, corte?: CorteDeLasMigas): Miga[] {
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
      ? `Corte del ${formatearFecha(corte.fechaDesde)} al ${formatearFecha(corte.fechaHasta)}`
      : `Corte ${corteId}`;
    migas.push({ texto: nombreDelCorte, ruta: esElCorte ? null : ['/cortes', corteId] });
    if (esElCorte) {
      return migas;
    }
  }
  migas.push({ texto: ruta.title ?? '', ruta: null });
  return migas;
}
