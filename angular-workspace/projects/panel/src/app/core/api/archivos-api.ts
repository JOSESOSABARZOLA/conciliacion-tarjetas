import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ArchivoCargado, ArchivoNoProcesado, TipoDeArchivo } from './contrato';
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
}
