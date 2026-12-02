import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import {
  EstadoDeExportacion,
  Exportacion as ExportacionDeLaApi,
  OpcionesDeExportacion,
  VistaPreviaDeExportacion,
} from '../../core/api/contrato';
import { ExportacionesApi } from '../../core/api/exportaciones-api';
import { mensajeDeError } from '../../core/http/problema';
import { AnularExportacion } from './anular-exportacion';
import { DocumentoDelErp, RegistrarDocumento } from './registrar-documento';
import { RegistrarRechazo } from './registrar-rechazo';

const NOMBRE_DEL_ESTADO: Record<EstadoDeExportacion, string> = {
  GENERADA: 'Generado',
  DEPOSITADA: 'Entregado al ERP',
  CONTABILIZADA: 'Contabilizado',
  FALLIDA: 'Rechazado por el ERP',
  ANULADA: 'Anulado',
};

/** Qué estados admiten cada acción (EST-07; AP-228). */
const SE_ENTREGA: EstadoDeExportacion[] = ['GENERADA'];
const SE_CONTABILIZA_O_RECHAZA: EstadoDeExportacion[] = ['DEPOSITADA'];
const SE_ANULA: EstadoDeExportacion[] = ['GENERADA', 'DEPOSITADA', 'FALLIDA'];

/**
 * SCR-013: el archivo al ERP de un corte (HU-043 a HU-046). Las opciones, la vista previa con su control contable, la
 * generación y las exportaciones del corte con sus transiciones (EST-07). Solo la plantilla de cuentas por cobrar
 * (AP-228); el modo piloto no está disponible.
 */
@Component({
  selector: 'conc-exportacion',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    MatCardModule,
    MatFormFieldModule,
    MatInputModule,
    MatCheckboxModule,
    MatButtonModule,
  ],
  templateUrl: './exportacion.html',
})
export class Exportacion implements OnInit {
  private readonly exportaciones = inject(ExportacionesApi);
  private readonly dialogo = inject(MatDialog);

  /** El corte de la ruta {@code exportacion/:corteId}. */
  readonly corteId = input.required<string>();

  protected readonly corte = computed(() => Number(this.corteId()));
  protected readonly fechaContable = new FormControl('', { nonNullable: true, validators: [Validators.required] });
  protected readonly confirmarParcial = new FormControl(false, { nonNullable: true });
  /** El formulario reactivo: sin él, el envío sería el nativo del navegador y recargaría la página. */
  protected readonly formulario = new FormGroup({
    fechaContable: this.fechaContable,
    confirmarParcial: this.confirmarParcial,
  });
  protected readonly opciones = signal<OpcionesDeExportacion | null>(null);
  protected readonly vistaPrevia = signal<VistaPreviaDeExportacion | null>(null);
  protected readonly lista = signal<ExportacionDeLaApi[]>([]);
  protected readonly error = signal<string | null>(null);
  protected readonly aviso = signal<string | null>(null);
  protected readonly enviando = signal(false);

  /** Las columnas de la vista previa, en el orden del archivo. */
  protected readonly columnas = computed(() => {
    const primera = this.vistaPrevia()?.preview[0]?.lineas[0];
    return primera ? Object.keys(primera.campos) : [];
  });

  async ngOnInit(): Promise<void> {
    await this.cargar();
  }

  protected nombreDelEstado(estado: EstadoDeExportacion): string {
    return NOMBRE_DEL_ESTADO[estado];
  }

  protected seEntrega(exportacion: ExportacionDeLaApi): boolean {
    return SE_ENTREGA.includes(exportacion.estado);
  }

  protected seContabilizaORechaza(exportacion: ExportacionDeLaApi): boolean {
    return SE_CONTABILIZA_O_RECHAZA.includes(exportacion.estado);
  }

  protected seAnula(exportacion: ExportacionDeLaApi): boolean {
    return SE_ANULA.includes(exportacion.estado);
  }

  protected rutaDelArchivo(id: number): string {
    return this.exportaciones.rutaDelArchivo(id);
  }

  protected async previsualizar(): Promise<void> {
    if (!this.fechaValida()) {
      return;
    }
    await this.hacer(async () => {
      this.vistaPrevia.set(
        await firstValueFrom(
          this.exportaciones.previsualizar(this.corte(), this.fechaContable.value, this.confirmarParcial.value),
        ),
      );
    });
  }

  protected async generar(): Promise<void> {
    if (!this.fechaValida()) {
      return;
    }
    await this.hacer(async () => {
      const generada = await firstValueFrom(
        this.exportaciones.generar(this.corte(), this.fechaContable.value, this.confirmarParcial.value),
      );
      this.vistaPrevia.set(null);
      this.aviso.set(
        generada.archivos
          .map((archivo) => `${archivo.nombre} generado: ${archivo.totalLineas} líneas por ${archivo.totalValor}.`)
          .join(' '),
      );
    });
  }

  protected async entregar(exportacion: ExportacionDeLaApi): Promise<void> {
    await this.hacer(async () => {
      await firstValueFrom(this.exportaciones.entregada(exportacion.id));
      this.aviso.set(`${exportacion.nombre} marcado como entregado al ERP.`);
    });
  }

  protected async registrarDocumento(exportacion: ExportacionDeLaApi): Promise<void> {
    const documento = await firstValueFrom(
      this.dialogo
        .open<RegistrarDocumento, void, DocumentoDelErp>(RegistrarDocumento, { width: '36rem' })
        .afterClosed(),
    );
    if (!documento) {
      return;
    }
    await this.hacer(async () => {
      await firstValueFrom(
        this.exportaciones.documento(exportacion.id, documento.numeroDocumentoErp, documento.fechaImportacion),
      );
      this.aviso.set(`${exportacion.nombre} contabilizado con el documento ${documento.numeroDocumentoErp}.`);
    });
  }

  protected async registrarRechazo(exportacion: ExportacionDeLaApi): Promise<void> {
    const detalle = await firstValueFrom(
      this.dialogo.open<RegistrarRechazo, void, string>(RegistrarRechazo, { width: '36rem' }).afterClosed(),
    );
    if (!detalle) {
      return;
    }
    await this.hacer(async () => {
      await firstValueFrom(this.exportaciones.rechazada(exportacion.id, detalle));
      this.aviso.set(`${exportacion.nombre} rechazado por el ERP. Anúlelo para volver a exportar sus vouchers.`);
    });
  }

  protected async anular(exportacion: ExportacionDeLaApi): Promise<void> {
    const motivo = await firstValueFrom(
      this.dialogo.open<AnularExportacion, void, string>(AnularExportacion, { width: '36rem' }).afterClosed(),
    );
    if (!motivo) {
      return;
    }
    await this.hacer(async () => {
      await firstValueFrom(this.exportaciones.anular(exportacion.id, motivo));
      this.aviso.set(`${exportacion.nombre} anulado: sus vouchers se pueden exportar otra vez.`);
    });
  }

  private fechaValida(): boolean {
    if (this.fechaContable.invalid) {
      this.fechaContable.markAsTouched();
      return false;
    }
    return true;
  }

  private async hacer(accion: () => Promise<void>): Promise<void> {
    this.enviando.set(true);
    try {
      await accion();
      this.error.set(null);
      await this.cargar();
    } catch (error) {
      this.error.set(mensajeDeError(error));
    } finally {
      this.enviando.set(false);
    }
  }

  private async cargar(): Promise<void> {
    try {
      const [opciones, lista] = await Promise.all([
        firstValueFrom(this.exportaciones.opciones(this.corte())),
        firstValueFrom(this.exportaciones.delCorte(this.corte())),
      ]);
      this.opciones.set(opciones);
      this.lista.set(lista);
    } catch (error) {
      this.error.set(mensajeDeError(error));
    }
  }
}
