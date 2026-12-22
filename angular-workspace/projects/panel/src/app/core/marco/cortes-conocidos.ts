import { inject, Injectable, signal } from '@angular/core';
import { catchError, forkJoin, map, Observable, of, shareReplay } from 'rxjs';
import { BancosApi } from '../api/bancos-api';
import { Banco, CorteDetalle } from '../api/contrato';
import { CortesApi } from '../api/cortes-api';
import { FechasDeLosVales } from '../../shared/formato/formatos';

/**
 * Lo que el marco sabe de un corte: su liquidador y las fechas de sus vales (AP-442). El liquidador no cambia; las
 * fechas llegan al preparar el corte (AP-444), y la pantalla del corte las anota al recargarlo.
 */
export interface CorteConocido extends FechasDeLosVales {
  liquidador: string;
}

/**
 * Los cortes que el marco ya conoce (OPA-021 y la lista de bancos), por su número. Los pide las migas al entrar en una
 * pantalla de un corte, una sola vez por corte; la banda de contexto (UXC-37) y el título de la página los leen sin hacer
 * otra llamada. Mientras no llegan, o si fallan, la banda dice el número del corte.
 */
@Injectable({ providedIn: 'root' })
export class CortesConocidos {
  private readonly cortesApi = inject(CortesApi);
  private readonly bancosApi = inject(BancosApi);

  private readonly cortes = signal<ReadonlyMap<string, CorteConocido>>(new Map());
  private readonly pedidos = new Set<string>();
  private bancos: Observable<Banco[]> | null = null;

  /** El corte, si ya llegó. Se puede leer dentro de un `computed`: cambia cuando llega. */
  delCorte(corteId: string | number | null | undefined): CorteConocido | undefined {
    return corteId === null || corteId === undefined ? undefined : this.cortes().get(String(corteId));
  }

  /**
   * Las fechas de los vales del corte, tal como acaban de llegar: al prepararlo dejan de ser nulas (AP-444). Solo si ya
   * se conoce el corte; si no, se piden con su liquidador.
   */
  anotar(corte: CorteDetalle): void {
    const corteId = String(corte.corteId);
    const conocido = this.cortes().get(corteId);
    if (conocido && (conocido.valesDesde !== corte.valesDesde || conocido.valesHasta !== corte.valesHasta)) {
      this.cortes.update((cortes) =>
        new Map(cortes).set(corteId, { ...conocido, valesDesde: corte.valesDesde, valesHasta: corte.valesHasta }),
      );
    }
  }

  /** Pide el corte la primera vez; si falla, se puede volver a pedir. */
  pedir(corteId: string): void {
    if (this.pedidos.has(corteId)) {
      return;
    }
    this.pedidos.add(corteId);
    this.bancos ??= this.bancosApi.todos().pipe(shareReplay(1));
    forkJoin([this.cortesApi.detalle(Number(corteId)), this.bancos])
      .pipe(
        map(([corte, bancos]) => ({
          liquidador: bancos.find((banco) => banco.id === corte.bancoId)?.nombre ?? `Liquidador ${corte.bancoId}`,
          valesDesde: corte.valesDesde,
          valesHasta: corte.valesHasta,
        })),
        catchError(() => {
          this.pedidos.delete(corteId);
          return of(null);
        }),
      )
      .subscribe((corte) => {
        if (corte) {
          this.cortes.update((cortes) => new Map(cortes).set(corteId, corte));
        }
      });
  }
}
