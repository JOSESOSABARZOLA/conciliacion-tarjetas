import { inject, Injectable, signal } from '@angular/core';
import { catchError, forkJoin, map, Observable, of, shareReplay } from 'rxjs';
import { BancosApi } from '../api/bancos-api';
import { Banco } from '../api/contrato';
import { CortesApi } from '../api/cortes-api';
import { formatearRangoDeFechas } from '../../shared/formato/formatos';

/** Lo que el marco sabe de un corte: su liquidador y sus fechas, que no cambian. */
export interface CorteConocido {
  liquidador: string;
  fechaDesde: string;
  fechaHasta: string;
}

/**
 * Los cortes que el marco ya conoce (OPA-021 y la lista de bancos), por su número. Los pide las migas al entrar en una
 * pantalla de un corte, una sola vez por corte; las pantallas los leen para su título (plan de la iteración 2, 1.6) sin
 * hacer otra llamada. Mientras no llegan, o si fallan, la pantalla se queda con su título sin liquidador.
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
          fechaDesde: corte.fechaDesde,
          fechaHasta: corte.fechaHasta,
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

/** El título de una pantalla de un corte: «Errores · Diners Club»; sin el corte todavía, solo «Errores» (1.6). */
export function tituloConLiquidador(pantalla: string, corte: CorteConocido | undefined): string {
  return corte ? `${pantalla} · ${corte.liquidador}` : pantalla;
}

/**
 * El contexto de una pantalla de un corte: «Corte del 04 al 10-nov-2026 · lo que…»; sin el corte, solo el texto, con
 * mayúscula inicial. El texto va en minúscula, como sigue al periodo.
 */
export function contextoDelCorte(corte: CorteConocido | undefined, texto: string): string {
  if (corte) {
    return `Corte del ${formatearRangoDeFechas(corte.fechaDesde, corte.fechaHasta)} · ${texto}`;
  }
  return texto.charAt(0).toUpperCase() + texto.slice(1);
}
