import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import {
  AccionDeError,
  ErrorDeConciliacion,
  ImporteAlErp,
  RastroDeError,
  ResultadoDeAcciones,
} from './contrato';
import { API } from './ruta';

/** Tratar los errores de la bandeja (OPA-027, OPA-028). */
@Injectable({ providedIn: 'root' })
export class ErroresApi {
  private readonly http = inject(HttpClient);

  /** Una acción sobre varios errores: cada uno se aplica o se rechaza por separado. */
  aplicar(
    errorIds: number[],
    accion: AccionDeError,
    justificacion: string | null = null,
    importeAlErp: ImporteAlErp | null = null,
  ): Observable<ResultadoDeAcciones> {
    const parametros = {
      ...(justificacion === null ? {} : { justificacion }),
      ...(importeAlErp === null ? {} : { importeAlErp }),
    };
    return this.http.post<ResultadoDeAcciones>(`${API}/errores/acciones`, { errorIds, accion, parametros });
  }

  /** El rastro del error: de dónde viene su vale, qué buscó el motor, qué encontró y su historia (OPA-081). */
  rastro(errorId: number): Observable<RastroDeError> {
    return this.http.get<RastroDeError>(`${API}/errores/${errorId}/rastro`);
  }

  /** Marca el error para investigación y lo asigna a un usuario que opera. */
  asignar(errorId: number, asignadoA: number): Observable<ErrorDeConciliacion> {
    return this.http.patch<ErrorDeConciliacion>(`${API}/errores/${errorId}`, { asignadoA });
  }
}
