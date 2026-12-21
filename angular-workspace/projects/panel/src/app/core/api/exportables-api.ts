import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { Exportable, Pagina, TipoDeExportable } from './contrato';
import { API } from './ruta';

/** Los exportables del periodo (OPA-047 a OPA-049). */
@Injectable({ providedIn: 'root' })
export class ExportablesApi {
  private readonly http = inject(HttpClient);

  /** Descargas por enlace: el servidor genera el Excel, lo archiva con su huella y audita la descarga. */
  rutaDeLoConciliado(corteId: number): string {
    return `${API}/cortes/${corteId}/exportables/conciliado.xlsx`;
  }

  rutaDeLosErrores(corteId: number): string {
    return `${API}/cortes/${corteId}/exportables/errores.xlsx`;
  }

  /**
   * El reporte del corte para su liquidador (OPA-083; AP-276): se genera al momento, no se archiva y su descarga queda en
   * la auditoría. Solo lo descarga quien opera.
   */
  rutaDelReporteParaElBanco(corteId: number): string {
    return `${API}/cortes/${corteId}/reporte-banco.xlsx`;
  }

  /**
   * Los vales del banco que no se conciliaron con las cuentas por cobrar, con su causa (OPA-088; AP-401). Solo lo
   * descarga quien opera, con el corte conciliado y sin cruces propuestos por decidir.
   */
  rutaDeLosRechazadosDelBanco(corteId: number): string {
    return `${API}/cortes/${corteId}/rechazados-banco.xlsx`;
  }

  /** Las cuentas por cobrar de AX que no se conciliaron (OPA-089; AP-401). Igual que el anterior. */
  rutaDeLosPendientesDeAx(corteId: number): string {
    return `${API}/cortes/${corteId}/pendientes-ax.xlsx`;
  }

  /** Las cuentas por cobrar de AX que se conciliaron con los vales del corte (OPA-091; AP-492). Igual que los anteriores. */
  rutaDeLosProcesadosDeAx(corteId: number): string {
    return `${API}/cortes/${corteId}/procesados-ax.xlsx`;
  }

  /** El asiento con que se registra el cobro del corte (OPA-092; AP-494). Igual que los anteriores. */
  rutaDelAsientoDeCobro(corteId: number): string {
    return `${API}/cortes/${corteId}/asiento-cobro.xlsx`;
  }

  /** El Excel archivado, tal cual, sin volver a generarlo (OPA-079). */
  rutaDelArchivado(id: number): string {
    return `${API}/exportables/${id}/archivo`;
  }

  historial(
    bancoId: number | null,
    tipo: TipoDeExportable | null,
    pagina: number,
    tamano: number,
  ): Observable<Pagina<Exportable>> {
    let params = new HttpParams().set('page', pagina).set('size', tamano);
    if (bancoId !== null) {
      params = params.set('bancoId', bancoId);
    }
    if (tipo !== null) {
      params = params.set('tipo', tipo);
    }
    return this.http.get<Pagina<Exportable>>(`${API}/exportables`, { params });
  }
}
