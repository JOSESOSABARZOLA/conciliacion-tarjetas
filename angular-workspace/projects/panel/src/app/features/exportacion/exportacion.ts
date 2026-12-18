import { AccionDeFila, AccionesDeFila } from '../../shared/acciones-de-fila/acciones-de-fila';
import { confirmar } from '../../shared/confirmacion/confirmacion';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Icono } from '../../shared/icono/icono';
import { Avisos } from '../../core/avisos/avisos';
import { formatearImporte } from '../../shared/formato/formatos';
import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { RouterLink } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { firstValueFrom } from 'rxjs';
import {
  EstadoDeExportacion,
  Exportacion as ExportacionDeLaApi,
  OpcionesDeExportacion,
  VistaPreviaDeExportacion,
} from '../../core/api/contrato';
import { ExportacionesApi } from '../../core/api/exportaciones-api';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { AnularExportacion } from './anular-exportacion';
import { CicloDeExportacion } from './ciclo-de-exportacion';
import { DocumentoDelErp, RegistrarDocumento } from './registrar-documento';
import { RegistrarRechazo } from './registrar-rechazo';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { aFechaDeLaApi, proveerFechas } from '../../core/fechas/fechas';
import { contextoDelCorte, CortesConocidos, tituloConLiquidador } from '../../core/marco/cortes-conocidos';
import { Copiable } from '../../shared/copiable/copiable';
import { ANCHO_DE_DIALOGO } from '../../shared/medidas/medidas';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';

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
  // El selector de fecha en dd/mm/aaaa (plan de la iteración 2, 1.4), solo donde se usa.
  providers: [proveerFechas()],
  imports: [
    Copiable,
    MatDatepickerModule,
    CicloDeExportacion,
    TarjetaDeDiagnostico,
    AccionesDeFila,
    EstadoVacio,
    EtiquetaDeEstado,
    FechaPipe,
    ImportePipe,
    Icono,
    ReactiveFormsModule,
    RouterLink,
    MatFormFieldModule,
    MatInputModule,
    MatCheckboxModule,
    MatButtonModule,
    Encabezado,
  ],
  templateUrl: './exportacion.html',
  styleUrl: './exportacion.scss',
})
export class Exportacion implements OnInit {
  private readonly exportaciones = inject(ExportacionesApi);
  private readonly avisos = inject(Avisos);
  private readonly dialogo = inject(MatDialog);
  /**
   * El auditor consulta sin actuar (AP-417, AP-425): ve las validaciones y los archivos con su estado; no genera,
   * entrega, registra ni anula, y no ve la vista previa ni la descarga, que el servidor reserva a quien opera.
   */
  protected readonly soloConsulta = !inject(Sesion).tieneRol(OPERAN);

  /** El corte de la ruta {@code exportacion/:corteId}. */
  readonly corteId = input.required<string>();

  protected readonly corte = computed(() => Number(this.corteId()));
  private readonly cortesConocidos = inject(CortesConocidos);
  /** El título y el contexto con el liquidador y las fechas del corte, como el prototipo (iteración 2, 1.6). */
  protected readonly titulo = computed(() =>
    tituloConLiquidador('Archivo para el ERP', this.cortesConocidos.delCorte(this.corte())),
  );
  protected readonly contexto = computed(() =>
    contextoDelCorte(this.cortesConocidos.delCorte(this.corte()), 'el archivo de cuentas por cobrar que se importa en el ERP, con su control contable'),
  );
  protected readonly fechaContable = new FormControl<Date | null>(null, { validators: [Validators.required] });
  protected readonly confirmarParcial = new FormControl(false, { nonNullable: true });
  /** El formulario reactivo: sin él, el envío sería el nativo del navegador y recargaría la página. */
  protected readonly formulario = new FormGroup({
    fechaContable: this.fechaContable,
    confirmarParcial: this.confirmarParcial,
  });
  /** Si se marcó exportar solo lo conciliado, para «Antes de generar». */
  protected readonly parcial = toSignal(this.confirmarParcial.valueChanges, { initialValue: false });
  protected readonly opciones = signal<OpcionesDeExportacion | null>(null);
  protected readonly vistaPrevia = signal<VistaPreviaDeExportacion | null>(null);
  protected readonly lista = signal<ExportacionDeLaApi[]>([]);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly enviando = signal(false);

  /**
   * Por qué no se puede generar: no queda nada por exportar, o hay errores abiertos sin «Exportar solo lo conciliado»,
   * con la misma regla que el backend. Las líneas y el conteo son los de las opciones del servidor; el backend vuelve a
   * comprobarlo al generar.
   */
  protected readonly motivoParaNoGenerar = computed(() => {
    const plantillas = this.opciones()?.plantillas ?? [];
    // Sin líneas por exportar en ninguna plantilla, según el servidor: solo se compara con 0, no se suma (1.8)
    if (plantillas.length > 0 && plantillas.every((plantilla) => plantilla.lineas === 0)) {
      return 'Todo lo conciliado ya está en un archivo generado.';
    }
    const pendientes = this.opciones()?.erroresPendientes ?? 0;
    if (pendientes === 0 || this.parcial()) {
      return null;
    }
    const errores = pendientes === 1 ? 'Queda 1 error abierto' : `Quedan ${pendientes} errores abiertos`;
    return `${errores}: resuélvalos o marque «Exportar solo lo conciliado».`;
  });
  /** Las columnas de la vista previa, en el orden del archivo. */
  protected readonly columnas = computed(() => {
    const primera = this.vistaPrevia()?.preview[0]?.lineas[0];
    return primera ? Object.keys(primera.campos) : [];
  });

  async ngOnInit(): Promise<void> {
    await this.cargar();
  }

  /** Las transiciones que admite el estado del archivo (EST-07), como acciones de su fila (CUI-09). */
  protected acciones(exportacion: ExportacionDeLaApi): AccionDeFila[] {
    if (this.soloConsulta) {
      return [];
    }
    const acciones: AccionDeFila[] = [];
    const ocupado = this.enviando();
    if (this.seEntrega(exportacion)) {
      acciones.push({ texto: 'Marcar entregado', deshabilitada: ocupado, ejecutar: () => void this.entregar(exportacion) });
    }
    if (this.seContabilizaORechaza(exportacion)) {
      acciones.push(
        { texto: 'Registrar documento', deshabilitada: ocupado, ejecutar: () => void this.registrarDocumento(exportacion) },
        { texto: 'Registrar rechazo', deshabilitada: ocupado, ejecutar: () => void this.registrarRechazo(exportacion) },
      );
    }
    if (this.seAnula(exportacion)) {
      acciones.push({
        texto: 'Anular',
        destructiva: true,
        deshabilitada: ocupado,
        ejecutar: () => void this.anular(exportacion),
      });
    }
    return acciones;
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
          this.exportaciones.previsualizar(this.corte(), aFechaDeLaApi(this.fechaContable.value), this.confirmarParcial.value),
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
        this.exportaciones.generar(this.corte(), aFechaDeLaApi(this.fechaContable.value), this.confirmarParcial.value),
      );
      this.vistaPrevia.set(null);
      this.avisos.exito(
        generada.archivos
          .map(
            (archivo) =>
              `${archivo.nombre} generado: ${archivo.totalLineas} líneas por ${formatearImporte(archivo.totalValor)}.`,
          )
          .join(' '),
      );
    });
  }

  /** Entregado no tiene vuelta atrás: se confirma (CUI-29). */
  protected async entregar(exportacion: ExportacionDeLaApi): Promise<void> {
    const confirmada = await confirmar(this.dialogo, {
      titulo: 'Marcar el archivo como entregado',
      consecuencia: `${exportacion.nombre} queda entregado al ERP. Después solo se puede registrar su documento o su rechazo.`,
      accion: 'Marcar entregado',
    });
    if (!confirmada) {
      return;
    }
    await this.hacer(async () => {
      await firstValueFrom(this.exportaciones.entregada(exportacion.id));
      this.avisos.exito(`${exportacion.nombre} marcado como entregado al ERP.`);
    });
  }

  protected async registrarDocumento(exportacion: ExportacionDeLaApi): Promise<void> {
    const documento = await firstValueFrom(
      this.dialogo
        .open<RegistrarDocumento, void, DocumentoDelErp>(RegistrarDocumento, { width: ANCHO_DE_DIALOGO.mediano })
        .afterClosed(),
    );
    if (!documento) {
      return;
    }
    await this.hacer(async () => {
      await firstValueFrom(
        this.exportaciones.documento(exportacion.id, documento.numeroDocumentoErp, documento.fechaImportacion),
      );
      this.avisos.exito(`${exportacion.nombre} contabilizado con el documento ${documento.numeroDocumentoErp}.`);
    });
  }

  protected async registrarRechazo(exportacion: ExportacionDeLaApi): Promise<void> {
    const detalle = await firstValueFrom(
      this.dialogo.open<RegistrarRechazo, void, string>(RegistrarRechazo, { width: ANCHO_DE_DIALOGO.mediano }).afterClosed(),
    );
    if (!detalle) {
      return;
    }
    await this.hacer(async () => {
      await firstValueFrom(this.exportaciones.rechazada(exportacion.id, detalle));
      this.avisos.exito(`${exportacion.nombre} rechazado por el ERP. Anúlelo para volver a exportar sus vales.`);
    });
  }

  protected async anular(exportacion: ExportacionDeLaApi): Promise<void> {
    const motivo = await firstValueFrom(
      this.dialogo.open<AnularExportacion, void, string>(AnularExportacion, { width: ANCHO_DE_DIALOGO.mediano }).afterClosed(),
    );
    if (!motivo) {
      return;
    }
    await this.hacer(async () => {
      await firstValueFrom(this.exportaciones.anular(exportacion.id, motivo));
      this.avisos.exito(`${exportacion.nombre} anulado: sus vales se pueden exportar otra vez.`);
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
      this.error.set(diagnosticoDe(error));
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
      this.error.set(diagnosticoDe(error));
    }
  }
}
