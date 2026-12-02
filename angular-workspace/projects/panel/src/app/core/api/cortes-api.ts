import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import {
  CorteDeBanco,
  CorteDetalle,
  ErrorDeConciliacion,
  FiltrosDeTransacciones,
  Pagina,
  ReprocesoLanzado,
  ResumenDeErrores,
  TransaccionDelCorte,
} from './contrato';
import { API } from './ruta';

@Injectable({ providedIn: 'root' })
export class CortesApi {
  private readonly http = inject(HttpClient);

  delBanco(bancoId: number): Observable<CorteDeBanco[]> {
    return this.http.get<CorteDeBanco[]>(`${API}/cortes`, { params: { bancoId } });
  }

  /** Un corte con sus liquidaciones, su lista para el cierre y sus corridas (OPA-073). */
  detalle(corteId: number): Observable<CorteDetalle> {
    return this.http.get<CorteDetalle>(`${API}/cortes/${corteId}`);
  }

  resumenDeErrores(corteId: number): Observable<ResumenDeErrores> {
    return this.http.get<ResumenDeErrores>(`${API}/cortes/${corteId}/errores/resumen`);
  }

  errores(
    corteId: number,
    motivo: string | null,
    pagina: number,
    tamano: number,
    estado: string | null = null,
  ): Observable<Pagina<ErrorDeConciliacion>> {
    let params = new HttpParams().set('page', pagina).set('size', tamano);
    if (motivo !== null) {
      params = params.set('motivo', motivo);
    }
    if (estado !== null) {
      params = params.set('estado', estado);
    }
    return this.http.get<Pagina<ErrorDeConciliacion>>(`${API}/cortes/${corteId}/errores`, { params });
  }

  /** Vuelve a cruzar solo los errores abiertos del corte (OPA-029); el avance se sigue con la corrida. */
  reprocesar(corteId: number): Observable<ReprocesoLanzado> {
    return this.http.post<ReprocesoLanzado>(`${API}/cortes/${corteId}/reproceso`, {});
  }

  /** El detalle voucher a voucher del corte, paginado en el servidor (OPA-022). */
  transacciones(
    corteId: number,
    filtros: FiltrosDeTransacciones,
    pagina: number,
    tamano: number,
    orden: string,
  ): Observable<Pagina<TransaccionDelCorte>> {
    const params = conFiltros(filtros).set('page', pagina).set('size', tamano).set('sort', orden);
    return this.http.get<Pagina<TransaccionDelCorte>>(`${API}/cortes/${corteId}/transacciones`, { params });
  }

  /** La exportación a Excel con los mismos filtros (OPA-023): un enlace que el navegador descarga con la sesión. */
  rutaDeLaExportacion(corteId: number, filtros: FiltrosDeTransacciones): string {
    const consulta = conFiltros(filtros).toString();
    return `${API}/cortes/${corteId}/transacciones/export.xlsx` + (consulta === '' ? '' : `?${consulta}`);
  }
}

function conFiltros(filtros: FiltrosDeTransacciones): HttpParams {
  let params = new HttpParams();
  if (filtros.estados.length > 0) {
    params = params.set('estado', filtros.estados.join(','));
  }
  if (filtros.marca !== null) {
    params = params.set('marca', filtros.marca);
  }
  if (filtros.texto !== null) {
    params = params.set('q', filtros.texto);
  }
  return params;
}
