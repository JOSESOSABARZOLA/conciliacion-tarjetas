import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { firstValueFrom } from 'rxjs';
import { ArchivosApi } from '../../core/api/archivos-api';
import { ArchivoRecibido, FilasObservadas } from '../../core/api/contrato';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';

/** Lo que recibe el detalle: el archivo de la fila y si quien mira puede anular. */
export interface DatosDelDetalle {
  archivo: ArchivoRecibido;
  liquidador: string;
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
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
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
      gap: 4px 12px;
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
      margin-top: 20px;
      padding-top: 16px;
      border-top: 1px solid var(--conc-separador);
    }
    h3 {
      margin: 0 0 8px;
      font-size: 0.875rem;
      line-height: 1.25rem;
      font-weight: 600;
    }
    .descarga {
      margin-top: 16px;
    }
    .motivo {
      width: 100%;
    }
  `,
})
export class DetalleDeArchivo {
  readonly datos = input.required<DatosDelDetalle>();
  /** Se anuló el archivo: la lista cierra el detalle y vuelve a leerse. */
  readonly anulado = output<void>();
  private readonly archivos = inject(ArchivosApi);

  protected readonly motivo = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(500)],
  });
  /** Con su grupo: un formulario sin [formGroup] se enviaría de forma nativa y recargaría la página. */
  protected readonly formulario = new FormGroup({ motivo: this.motivo });
  protected readonly anulando = signal(false);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly descarga = computed(() => this.archivos.contenido(this.datos().archivo.id));
  /** Las filas que la lectura dejó observadas o apartadas, tal como llegaron (OPA-082; AP-276). */
  protected readonly filas = signal<FilasObservadas | null>(null);

  constructor() {
    // Cada archivo que se abre en el panel trae sus filas observadas, y empieza sin motivo ni error
    effect(() => {
      const archivoId = this.datos().archivo.id;
      untracked(() => {
        this.filas.set(null);
        this.error.set(null);
        this.formulario.reset();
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

  protected sePuedeAnular(): boolean {
    return this.datos().puedeAnular && this.datos().archivo.estado !== 'ANULADO';
  }

  protected async anular(): Promise<void> {
    if (this.motivo.invalid || this.motivo.value.trim() === '') {
      this.motivo.markAsTouched();
      return;
    }
    this.anulando.set(true);
    this.error.set(null);
    try {
      await firstValueFrom(this.archivos.anular(this.datos().archivo.id, this.motivo.value.trim()));
      this.anulado.emit();
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.anulando.set(false);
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
