import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { DetalleDeVoucher } from './contrato';
import { API } from './ruta';

/** Un vale de un corte por su id (OPA-086; AP-302). */
@Injectable({ providedIn: 'root' })
export class TransaccionesApi {
  private readonly http = inject(HttpClient);

  /** Contra qué cruzó, con qué regla y qué le pasó. */
  detalle(transaccionId: number): Observable<DetalleDeVoucher> {
    return this.http.get<DetalleDeVoucher>(`${API}/transacciones/${transaccionId}`);
  }
}
