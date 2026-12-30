import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ArchivosApi } from '../../core/api/archivos-api';
import { ArchivoRecibido, FilasObservadas } from '../../core/api/contrato';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { Copiable } from '../../shared/copiable/copiable';
import { conMiles } from '../../shared/paginacion/paginacion';

/** Lo que recibe el detalle: el archivo de la fila y si quien mira puede anular. */
export interface DatosDelDetalle {
  archivo: ArchivoRecibido;
  liquidador: string;
  /** El tipo en palabras: «Liquidación del liquidador». */
  tipo: string;
  puedeAnular: boolean;
}

/**
 * SCR-004: el detalle de un archivo recibido. Va en el panel lateral de la lista de archivos (rediseño, plan §7); su
 * descarga y su anulación van al pie del panel, en `conc-acciones-de-archivo` (F45, AP-485).
 */
@Component({
  selector: 'conc-detalle-de-archivo',
  imports: [
    TarjetaDeDiagnostico,
    EtiquetaDeEstado,
    FechaHoraPipe,
    ImportePipe,
    Copiable,
  ],
  templateUrl: './detalle-de-archivo.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    :host {
      display: block;
    }
    .ficha {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: var(--conc-espacio-1) var(--conc-espacio-3);
      margin: 0;
    }
    .ficha dt {
      color: var(--conc-texto-secundario);
    }
    .ficha dd {
      margin: 0;
      min-width: 0;
      overflow-wrap: anywhere;
    }
    .ficha dd.numero {
      text-align: start;
    }
    section {
      margin-top: var(--conc-espacio-5);
      padding-top: var(--conc-espacio-4);
      border-top: 1px solid var(--conc-separador);
    }
    h3 {
      margin: 0 0 var(--conc-espacio-2);
      font-size: var(--conc-tamano-cuerpo);
      line-height: var(--conc-interlinea-cuerpo);
      font-weight: var(--conc-peso-semi);
    }
  `,
})
export class DetalleDeArchivo {
  readonly datos = input.required<DatosDelDetalle>();
  private readonly archivos = inject(ArchivosApi);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly conMiles = conMiles;

  /** El origen en palabras, no como código (UXA-25). */
  protected readonly origen = computed(() => ORIGEN[this.datos().archivo.origen] ?? this.datos().archivo.origen);
  /** Quién lo cargó; el usuario técnico de la recepción automática, en palabras (UXA-25). */
  protected readonly autor = computed(() => {
    const quien = this.datos().archivo.cargadoPor;
    return quien === USUARIO_TECNICO ? 'Recepción automática' : `por ${quien}`;
  });

  /** Las filas que la lectura dejó observadas o apartadas, tal como llegaron (OPA-082; AP-276). */
  protected readonly filas = signal<FilasObservadas | null>(null);

  /** Un archivo rechazado enseña qué filas revisar; uno aceptado, las que dejó fuera (AP-541). */
  protected readonly rechazado = computed(() => this.datos().archivo.estado === 'RECHAZADO');

  constructor() {
    // Cada archivo que se abre en el panel trae sus filas observadas, y empieza sin motivo ni error
    effect(() => {
      const archivoId = this.datos().archivo.id;
      untracked(() => {
        this.filas.set(null);
        this.error.set(null);
        void this.cargarFilas(archivoId);
      });
    });
  }

  protected tipo(tipo: string): string {
    return tipo === 'APARTADA' ? 'Apartada' : 'Observada';
  }

  /** «COLUMNA: valor; COLUMNA: valor», como llegó. */
  protected contenido(fila: FilasObservadas['filas'][number]): string {
    return fila.contenido.map((celda) => `${celda.columna}: ${celda.valor ?? ''}`).join('; ');
  }

  private async cargarFilas(archivoId: number): Promise<void> {
    try {
      this.filas.set(await firstValueFrom(this.archivos.filasObservadas(archivoId)));
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }
}

const ORIGEN: Record<string, string> = { SFTP: 'Recibido por SFTP', CARGA_MANUAL: 'Carga manual' };
/** El usuario técnico que firma lo que recibe la recepción automática (semillas del modelo, SEC-015). */
const USUARIO_TECNICO = 'SISTEMA';
