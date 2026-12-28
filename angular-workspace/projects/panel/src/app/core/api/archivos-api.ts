import { HttpClient, HttpEvent, HttpEventType, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { distinctUntilChanged, filter, map, Observable } from 'rxjs';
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

/** Lo que responde la carga: el archivo validado o cargado, o el repetido o rechazado. */
export type ResultadoDeCarga = ArchivoCargado | ArchivoNoProcesado;

/**
 * El avance de una carga (AP-320). Mientras sube, los bytes enviados: es el avance técnico de la transferencia, no una
 * cifra de negocio. Después, el servidor valida y, según el tipo, carga el archivo en la misma petición sin informar su
 * avance. Al final, su resultado.
 */
export type AvanceDeCarga =
  | { fase: 'subiendo'; cargados: number; total: number | null }
  | { fase: 'validando' }
  | { fase: 'listo'; resultado: ResultadoDeCarga };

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

  /**
   * Sube un archivo como `cargar()` e informa su avance (AP-320). El avance de la subida solo lo da el backend HTTP por
   * XHR (`withXhr()` en `app.config.ts`): el de Fetch, el que Angular usa por omisión, rechaza la petición. Con
   * `proceso`, el archivo es parte de un proceso de carga de varias liquidaciones (AP-369; contrato 0.27.0-borrador).
   */
  cargarConAvance(
    archivo: File,
    tipo: TipoDeArchivo,
    bancoId: number | null,
    proceso: string | null = null,
  ): Observable<AvanceDeCarga> {
    const datos = new FormData();
    datos.append('archivo', archivo, archivo.name);
    datos.append('tipo', tipo);
    if (bancoId !== null) {
      datos.append('bancoId', String(bancoId));
    }
    // Las liquidaciones subidas juntas comparten un proceso: van a un solo corte y una sola corrida (AP-369)
    if (proceso !== null) {
      datos.append('proceso', proceso);
    }
    return this.http
      .post<ResultadoDeCarga>(`${API}/archivos`, datos, { reportUploadProgress: true, observe: 'events' })
      .pipe(
        map((evento) => avanceDe(evento, archivo.size)),
        filter((avance): avance is AvanceDeCarga => avance !== null),
        // El último trozo puede informarse más de una vez: «validando» se anuncia una sola
        distinctUntilChanged((antes, ahora) => antes.fase === 'validando' && ahora.fase === 'validando'),
      );
  }

  /** Los archivos recibidos, en el orden pedido: «recibidoAt,desc» (OPA-007). */
  lista(filtros: FiltrosDeArchivos, pagina: number, tamano: number, orden = 'recibidoAt,desc'): Observable<Pagina<ArchivoRecibido>> {
    let params = new HttpParams().set('page', pagina).set('size', tamano).set('sort', orden);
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

/** Lo que dice cada evento de la petición sobre la carga; `null` si no dice nada nuevo. */
function avanceDe(evento: HttpEvent<ResultadoDeCarga>, tamano: number): AvanceDeCarga | null {
  switch (evento.type) {
    case HttpEventType.Sent:
      return { fase: 'subiendo', cargados: 0, total: tamano > 0 ? tamano : null };
    case HttpEventType.UploadProgress: {
      const total = evento.total ?? null;
      return total !== null && evento.loaded >= total
        ? { fase: 'validando' }
        : { fase: 'subiendo', cargados: evento.loaded, total };
    }
    case HttpEventType.Response:
      return { fase: 'listo', resultado: evento.body as ResultadoDeCarga };
    default:
      return null;
  }
}
