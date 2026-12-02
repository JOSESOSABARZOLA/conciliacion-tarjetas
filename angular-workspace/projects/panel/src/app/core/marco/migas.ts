import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRouteSnapshot, NavigationEnd, Router, RouterLink } from '@angular/router';
import { filter, map, startWith } from 'rxjs';

/** Un nivel de las migas: con ruta, se puede volver a él. */
export interface Miga {
  texto: string;
  ruta: (string | number)[] | null;
}

/**
 * CUI-33: dónde se está y cómo volver. Sale de la ruta: el módulo (`data.modulo`), el corte si la pantalla es de un
 * corte, y el título de la pantalla. No se muestra en el tablero ni en las pantallas sin módulo, como el acceso.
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
      gap: 0.25rem;
      margin: 0 0 0.75rem;
      padding: 0;
      list-style: none;
      font: var(--mat-sys-body-medium);
      color: var(--mat-sys-on-surface-variant);
    }
    .migas li + li::before {
      content: '›';
      margin-right: 0.25rem;
    }
    .migas a {
      color: var(--mat-sys-primary);
    }
  `,
})
export class Migas {
  private readonly router = inject(Router);

  protected readonly migas = toSignal(
    this.router.events.pipe(
      filter((evento) => evento instanceof NavigationEnd),
      startWith(null),
      map(() => migasDe(this.router.routerState.snapshot.root)),
    ),
    { initialValue: [] as Miga[] },
  );
}

/** Las migas de la pantalla más interna de la ruta. */
export function migasDe(raiz: ActivatedRouteSnapshot): Miga[] {
  let ruta = raiz;
  while (ruta.firstChild) {
    ruta = ruta.firstChild;
  }
  const modulo = ruta.data['modulo'] as string | undefined;
  if (!modulo) {
    return [];
  }
  const migas: Miga[] = [
    { texto: 'Inicio', ruta: ['/dashboard'] },
    { texto: modulo, ruta: null },
  ];
  const corte = ruta.paramMap.get('corteId');
  const esElCorte = ruta.routeConfig?.path === 'cortes/:corteId';
  if (corte && !esElCorte) {
    migas.push({ texto: `Corte ${corte}`, ruta: ['/cortes', corte] });
  }
  migas.push({ texto: esElCorte && corte ? `Corte ${corte}` : (ruta.title ?? ''), ruta: null });
  return migas;
}
