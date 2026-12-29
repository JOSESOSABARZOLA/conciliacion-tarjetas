import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { map, Observable } from 'rxjs';
import { AccionDeAuditoria, DetalleDeEventoDeAuditoria, EventoDeAuditoria, Pagina } from './contrato';
import { API } from './ruta';

/** Los filtros de la auditoría; uno vacío no filtra. */
export interface FiltrosDeAuditoria {
  desde: string;
  hasta: string;
  usuarioId: number | null;
  bancoId: number | null;
  acciones: string[];
}

/** La auditoría (OPA-056 a OPA-058 y OPA-095). */
@Injectable({ providedIn: 'root' })
export class AuditoriaApi {
  private readonly http = inject(HttpClient);

  buscar(filtros: FiltrosDeAuditoria, pagina: number, tamano: number, orden: string): Observable<Pagina<EventoDeAuditoria>> {
    const params = parametros(filtros).set('page', pagina).set('size', tamano).set('sort', orden);
    return this.http.get<Pagina<EventoDeAuditoria>>(`${API}/auditoria`, { params });
  }

  /** Las acciones que se auditan, con su nombre, para elegir en el filtro. */
  acciones(): Observable<AccionDeAuditoria[]> {
    return this.http.get<{ acciones: AccionDeAuditoria[] }>(`${API}/auditoria/acciones`).pipe(map(({ acciones }) => acciones));
  }

  detalle(id: number): Observable<DetalleDeEventoDeAuditoria> {
    return this.http.get<DetalleDeEventoDeAuditoria>(`${API}/auditoria/${id}`);
  }

  /** El Excel con los mismos filtros, por enlace: lo genera el servidor. */
  rutaDelExcel(filtros: FiltrosDeAuditoria): string {
    const consulta = parametros(filtros).toString();
    return `${API}/auditoria/export.xlsx${consulta ? '?' + consulta : ''}`;
  }
}

function parametros(filtros: FiltrosDeAuditoria): HttpParams {
  let params = new HttpParams();
  if (filtros.desde !== '') {
    params = params.set('desde', filtros.desde);
  }
  if (filtros.hasta !== '') {
    params = params.set('hasta', filtros.hasta);
  }
  if (filtros.usuarioId !== null) {
    params = params.set('usuarioId', filtros.usuarioId);
  }
  if (filtros.bancoId !== null) {
    params = params.set('bancoId', filtros.bancoId);
  }
  for (const accion of filtros.acciones) {
    params = params.append('accion', accion);
  }
  return params;
}
