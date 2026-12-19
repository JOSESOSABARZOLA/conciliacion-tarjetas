import { inject, Injectable, signal } from '@angular/core';
import { catchError, forkJoin, map, Observable, of, shareReplay } from 'rxjs';
import { BancosApi } from '../api/bancos-api';
import { Banco, CorteDetalle } from '../api/contrato';
import { CortesApi } from '../api/cortes-api';
import { FechasDeLosVales, nombreDelCorte } from '../../shared/formato/formatos';

/**
 * Lo que el marco sabe de un corte: su liquidador y las fechas de sus vales (AP-442). El liquidador no cambia; las
 * fechas llegan al preparar el corte (AP-444), y la pantalla del corte las anota al recargarlo.
 */
export interface CorteConocido extends FechasDeLosVales {
  liquidador: string;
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

/** El título de una pantalla de un corte: «Errores · Diners Club»; sin el corte todavía, solo «Errores» (1.6). */
export function tituloConLiquidador(pantalla: string, corte: CorteConocido | undefined): string {
  return corte ? `${pantalla} · ${corte.liquidador}` : pantalla;
}

/**
 * El contexto de una pantalla de un corte: «Corte del 04 al 10-nov-2026 · lo que…», con las fechas de sus vales; sin el corte, solo el texto, con
 * mayúscula inicial. El texto va en minúscula, como sigue al periodo.
 */
export function contextoDelCorte(corte: CorteConocido | undefined, texto: string): string {
  if (corte) {
    return `${nombreDelCorte(corte)} · ${texto}`;
  }
  return texto.charAt(0).toUpperCase() + texto.slice(1);
}
