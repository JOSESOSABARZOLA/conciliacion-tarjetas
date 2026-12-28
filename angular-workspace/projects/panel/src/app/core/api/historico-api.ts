import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ElementoDelHistorico, Pagina, TipoDelHistorico } from './contrato';
import { API } from './ruta';

/** Los filtros del histórico; uno vacío no filtra. */
export interface FiltrosDelHistorico {
  bancoId: number | null;
  desde: string;
  hasta: string;
  tipo: TipoDelHistorico | '';
  estado: string;
  texto: string;
}

/** El histórico (OPA-050, OPA-051). */
@Injectable({ providedIn: 'root' })
export class HistoricoApi {
  private readonly http = inject(HttpClient);

  buscar(filtros: FiltrosDelHistorico, pagina: number, tamano: number, orden: string): Observable<Pagina<ElementoDelHistorico>> {
    const params = parametros(filtros).set('page', pagina).set('size', tamano).set('sort', orden);
    return this.http.get<Pagina<ElementoDelHistorico>>(`${API}/historico`, { params });
  }

  /** El Excel con los mismos filtros, por enlace: lo genera el servidor. */
  rutaDelExcel(filtros: FiltrosDelHistorico): string {
    const consulta = parametros(filtros).toString();
    return `${API}/historico/export.xlsx${consulta ? '?' + consulta : ''}`;
  }
}

function parametros(filtros: FiltrosDelHistorico): HttpParams {
  let params = new HttpParams();
  if (filtros.bancoId !== null) {
    params = params.set('bancoId', filtros.bancoId);
  }
  for (const [nombre, valor] of [
    ['desde', filtros.desde],
    ['hasta', filtros.hasta],
    ['tipo', filtros.tipo],
    ['estado', filtros.estado.trim()],
    ['q', filtros.texto.trim()],
  ] as const) {
    if (valor !== '') {
      params = params.set(nombre, valor);
    }
  }
  return params;
}
