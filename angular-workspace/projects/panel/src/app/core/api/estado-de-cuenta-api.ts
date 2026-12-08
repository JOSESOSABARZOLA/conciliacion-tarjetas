import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import {
  DecisionDeAcreditacion,
  EstadoDeCuenta,
  LiquidacionContraEstadoDeCuenta,
  ResumenEstadoDeCuenta,
} from './contrato';
import { API } from './ruta';

/**
 * La conciliación de un corte contra el estado de cuenta (OPA-075 a OPA-078, OPA-084 y OPA-085; AP-226, AP-277, AP-286,
 * AP-296).
 */
@Injectable({ providedIn: 'root' })
export class EstadoDeCuentaApi {
  private readonly http = inject(HttpClient);

  /** OPA-084 (AP-286): el libro de cuadre del corte en Excel; lo genera el backend al momento y queda en la auditoría. */
  rutaDelLibroDeCuadre(corteId: number): string {
    return `${API}/cortes/${corteId}/libro-de-cuadre.xlsx`;
  }

  vista(corteId: number): Observable<EstadoDeCuenta> {
    return this.http.get<EstadoDeCuenta>(`${API}/cortes/${corteId}/estado-cuenta`);
  }

  /** Propone los cruces que una persona tiene que confirmar. */
  cruzar(corteId: number): Observable<ResumenEstadoDeCuenta> {
    return this.http.post<ResumenEstadoDeCuenta>(`${API}/cortes/${corteId}/estado-cuenta/cruzar`, {});
  }

  /** Con otro monto, la justificación es obligatoria: quien confirma acepta la diferencia (AP-277). */
  confirmar(cruceId: number, justificacion?: string): Observable<LiquidacionContraEstadoDeCuenta> {
    return this.http.post<LiquidacionContraEstadoDeCuenta>(
      `${API}/cruces-bancarios/${cruceId}/confirmar`,
      justificacion === undefined ? {} : { justificacion },
    );
  }

  rechazar(cruceId: number, motivo: string): Observable<LiquidacionContraEstadoDeCuenta> {
    return this.http.post<LiquidacionContraEstadoDeCuenta>(`${API}/cruces-bancarios/${cruceId}/rechazar`, { motivo });
  }

  /** OPA-085 (AP-296): cuál de sus créditos posibles es el pago de la liquidación, uno o varios, o ninguno. */
  decidirAcreditacion(
    liquidacionId: number,
    decision: DecisionDeAcreditacion,
  ): Observable<LiquidacionContraEstadoDeCuenta> {
    return this.http.post<LiquidacionContraEstadoDeCuenta>(
      `${API}/liquidaciones/${liquidacionId}/decidir-acreditacion`,
      decision,
    );
  }
}
