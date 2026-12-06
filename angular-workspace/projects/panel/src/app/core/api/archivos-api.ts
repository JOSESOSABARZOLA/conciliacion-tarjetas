import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import {
  ArchivoCargado,
  ArchivoNoProcesado,
  ArchivoRecibido,
  FilasObservadas,
  FiltrosDeArchivos,
  Pagina,
  TipoDeArchivo,
} from './contrato';
import { API } from './ruta';

@Injectable({ providedIn: 'root' })
export class ArchivosApi {
  private readonly http = inject(HttpClient);

  /** Sube un archivo; el backend lo valida en la misma petición y, si es el reporte del ERP, lo carga. */
  cargar(archivo: File, tipo: TipoDeArchivo, bancoId: number | null): Observable<ArchivoCargado | ArchivoNoProcesado> {
    const datos = new FormData();
    datos.append('archivo', archivo, archivo.name);
    datos.append('tipo', tipo);
    if (bancoId !== null) {
      datos.append('bancoId', String(bancoId));
    }
    return this.http.post<ArchivoCargado | ArchivoNoProcesado>(`${API}/archivos`, datos);
  }

  /** Los archivos recibidos, del más reciente al más antiguo (OPA-007). */
  lista(filtros: FiltrosDeArchivos, pagina: number, tamano: number): Observable<Pagina<ArchivoRecibido>> {
    let params = new HttpParams().set('page', pagina).set('size', tamano);
    if (filtros.bancoId !== null) {
      params = params.set('bancoId', filtros.bancoId);
    }
    if (filtros.tipo !== null) {
      params = params.set('tipo', filtros.tipo);
    }
    if (filtros.estado !== null) {
      params = params.set('estado', filtros.estado);
    }
    return this.http.get<Pagina<ArchivoRecibido>>(`${API}/archivos`, { params });
  }

  /** La dirección del original, para descargarlo con la sesión del navegador (OPA-010). */
  contenido(id: number): string {
    return `${API}/archivos/${id}/contenido`;
  }

  /** Las filas observadas o apartadas, con su motivo y su contenido tal como llegó (OPA-082; AP-276). */
  filasObservadas(id: number): Observable<FilasObservadas> {
    return this.http.get<FilasObservadas>(`${API}/archivos/${id}/filas-observadas`);
  }

  /** Anula el archivo y, si es una entrega, sus Excel (OPA-011, provisional hasta Q-65). */
  anular(id: number, motivo: string): Observable<ArchivoRecibido> {
    return this.http.post<ArchivoRecibido>(`${API}/archivos/${id}/anular`, { motivo });
  }
}
