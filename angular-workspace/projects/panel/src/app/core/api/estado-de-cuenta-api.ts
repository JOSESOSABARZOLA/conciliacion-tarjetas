import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import {
  ConfirmacionEnBloque,
  DecisionDeAcreditacion,
  EstadoDeCuenta,
  LiquidacionContraEstadoDeCuenta,
  ResumenEstadoDeCuenta,
} from './contrato';
import { API } from './ruta';

/**
 * La conciliación de un corte contra el estado de cuenta (OPA-075 a OPA-078, OPA-084, OPA-085, OPA-087 y OPA-090;
 * AP-226, AP-277, AP-286, AP-296, AP-372, AP-403).
 */
@Injectable({ providedIn: 'root' })
export class EstadoDeCuentaApi {
  private readonly http = inject(HttpClient);

  /** OPA-084 (AP-286): el libro de cuadre del corte en Excel; lo genera el backend al momento y queda en la auditoría. */
  rutaDelLibroDeCuadre(corteId: number): string {
    return `${API}/cortes/${corteId}/libro-de-cuadre.xlsx`;
  }

  /** OPA-090 (AP-403): la plantilla de apoyo del corte, con los vales que el banco ya pagó; solo para quien opera. */
  rutaDeLaPlantilla(corteId: number): string {
    return `${API}/cortes/${corteId}/plantilla.xlsx`;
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

  /**
   * OPA-087 (AP-372): confirma en un solo acto las liquidaciones que cuadran al centavo, todas o las elegidas. Se llama
   * solo después de que la persona marcó que revisó el estado de cuenta: por eso lleva `revisado`. Qué cuadra lo decide
   * el backend.
   */
  confirmarExactos(corteId: number, cruceIds?: readonly number[]): Observable<ConfirmacionEnBloque> {
    return this.http.post<ConfirmacionEnBloque>(
      `${API}/cortes/${corteId}/estado-cuenta/confirmar-exactos`,
      cruceIds === undefined ? { revisado: true } : { revisado: true, cruceIds },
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
