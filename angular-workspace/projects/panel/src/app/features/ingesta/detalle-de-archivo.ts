import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { firstValueFrom } from 'rxjs';
import { ArchivosApi } from '../../core/api/archivos-api';
import { ArchivoRecibido, FilasObservadas } from '../../core/api/contrato';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { DescargaArchivoService } from '../../core/descargas/descarga-archivo';
import { BarraDeDescargas, Descarga } from '../../shared/barra-de-descargas/barra-de-descargas';
import { justificar } from '../../shared/dialogo-con-justificacion/dialogo-con-justificacion';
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
 * SCR-004: el detalle de un archivo recibido, su descarga y su anulación (provisional hasta Q-65). Va en el panel lateral
 * de la lista de archivos (rediseño, plan §7): al anular, avisa a la lista con `anulado`.
 */
@Component({
  selector: 'conc-detalle-de-archivo',
  imports: [
    TarjetaDeDiagnostico,
    EtiquetaDeEstado,
    FechaHoraPipe,
    ImportePipe,
    MatButtonModule,
    BarraDeDescargas,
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
    section,
    .anulacion {
      margin-top: var(--conc-espacio-5);
      padding-top: var(--conc-espacio-4);
      border-top: 1px solid var(--conc-separador);
    }
    h3 {
      margin: 0 0 var(--conc-espacio-2);
      font-size: var(--conc-tamano-cuerpo);
      line-height: var(--conc-interlinea-cuerpo);
      font-weight: 600;
    }
    .descarga {
      margin-top: var(--conc-espacio-4);
    }
    .anulacion p {
      margin: 0 0 var(--conc-espacio-3);
    }
  `,
})
export class DetalleDeArchivo {
  readonly datos = input.required<DatosDelDetalle>();
  /** Se anuló el archivo: la lista cierra el detalle y vuelve a leerse. */
  readonly anulado = output<void>();
  private readonly archivos = inject(ArchivosApi);
  private readonly descargasApi = inject(DescargaArchivoService);
  private readonly dialogo = inject(MatDialog);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly conMiles = conMiles;

  /** El origen en palabras, no como código (UXA-25). */
  protected readonly origen = computed(() => ORIGEN[this.datos().archivo.origen] ?? this.datos().archivo.origen);
  /** Quién lo cargó; el usuario técnico de la recepción automática, en palabras (UXA-25). */
  protected readonly autor = computed(() => {
    const quien = this.datos().archivo.cargadoPor;
    return quien === USUARIO_TECNICO ? 'Recepción automática' : `por ${quien}`;
  });

  /** La descarga del original con su nombre y su error explicado (UXA-21; AP-057 §5.1). */
  protected readonly descargas = computed<Descarga[]>(() => [
    { clave: 'original', texto: 'Descargar el original', formato: extension(this.datos().archivo.nombreOriginal) },
  ]);
  protected readonly preparando = signal<string | null>(null);
  protected readonly errorDeDescarga = signal<Diagnostico | null>(null);
  /** Las filas que la lectura dejó observadas o apartadas, tal como llegaron (OPA-082; AP-276). */
  protected readonly filas = signal<FilasObservadas | null>(null);

  constructor() {
    // Cada archivo que se abre en el panel trae sus filas observadas, y empieza sin motivo ni error
    effect(() => {
      const archivoId = this.datos().archivo.id;
      untracked(() => {
        this.filas.set(null);
        this.error.set(null);
        this.errorDeDescarga.set(null);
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

  /** Qué deja inválido anular, según el tipo de archivo (AP-321). */
  protected readonly efectoDeAnular = computed(() => efectoDeAnular(this.datos().archivo.tipo));

  /** Lo que dice el diálogo y la sección de anular: los mismos textos y la misma regla de hoy (AP-321; Q-65). */
  protected readonly consecuenciaDeAnular = computed(
    () =>
      `Un archivo anulado ya no se usa para nada: ${this.efectoDeAnular()} No se puede deshacer, pero el mismo archivo ` +
      'se puede volver a subir. No se puede anular lo que ya usó una corrida completada ni un estado de cuenta con un ' +
      'cruce bancario confirmado. Regla provisional hasta que VERIS defina quién anula.',
  );

  protected async descargarElOriginal(): Promise<void> {
    const archivo = this.datos().archivo;
    this.preparando.set('original');
    this.errorDeDescarga.set(null);
    try {
      await this.descargasApi.descargar(this.archivos.contenido(archivo.id), archivo.nombreOriginal);
    } catch (error) {
      this.errorDeDescarga.set(diagnosticoDe(error));
    } finally {
      this.preparando.set(null);
    }
  }

  protected sePuedeAnular(): boolean {
    return this.datos().puedeAnular && this.datos().archivo.estado !== 'ANULADO';
  }

  /** Anular con el diálogo común con justificación (UXC-10): pide el motivo y explica un error sin perderlo. */
  protected async anular(): Promise<void> {
    const archivo = this.datos().archivo;
    const motivo = await justificar(this.dialogo, {
      titulo: 'Anular el archivo',
      sobretitulo: `${archivo.nombreOriginal} · ${this.datos().tipo}`,
      consecuencia: this.consecuenciaDeAnular(),
      accion: 'Anular',
      destructiva: true,
      irreversible: true,
      etiqueta: 'Motivo de la anulación',
      guardar: async (texto) => {
        try {
          await firstValueFrom(this.archivos.anular(archivo.id, texto));
        } catch (error) {
          throw diagnosticoDe(error);
        }
      },
    });
    if (motivo !== null) {
      this.anulado.emit();
    }
  }

}

function efectoDeAnular(tipo: string): string {
  switch (tipo) {
    case 'LIQUIDACION':
      return (
        'sus vales y sus liquidaciones quedan anulados y sus errores, descartados; si es una entrega, también' +
        ' sus Excel.'
      );
    case 'PARTIDAS_ABIERTAS_ERP':
      return (
        'sus cuentas por cobrar dejan de estar vigentes y, si es el último reporte del ERP, no se podrá' +
        ' conciliar hasta cargar otro.'
      );
    case 'ESTADO_CUENTA':
      return 'sus movimientos quedan anulados y sus cruces bancarios propuestos, rechazados.';
    default:
      return '';
  }
}

const ORIGEN: Record<string, string> = { SFTP: 'Recibido por SFTP', CARGA_MANUAL: 'Carga manual' };
/** El usuario técnico que firma lo que recibe la recepción automática (semillas del modelo, SEC-015). */
const USUARIO_TECNICO = 'SISTEMA';

/** El formato del archivo por su extensión, para el botón de descarga: «XLSX», «ZIP». */
function extension(nombre: string): string {
  const partes = nombre.split('.');
  return partes.length > 1 ? (partes.at(-1) as string).toUpperCase() : 'archivo';
}
