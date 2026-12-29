import { corteCerrado } from '../corte/corte-actual';
import { AccionDeFila, AccionesDeFila } from '../../shared/acciones-de-fila/acciones-de-fila';
import { confirmar } from '../../shared/confirmacion/confirmacion';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Icono } from '../../shared/icono/icono';
import { Avisos } from '../../core/avisos/avisos';
import { BreakpointObserver } from '@angular/cdk/layout';
import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { toSignal } from '@angular/core/rxjs-interop';
import { map } from 'rxjs';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { firstValueFrom } from 'rxjs';
import {
  EstadoDeExportacion,
  Exportacion as ExportacionDeLaApi,
  OpcionesDeExportacion,
} from '../../core/api/contrato';
import { ExportacionesApi } from '../../core/api/exportaciones-api';
import { conDiagnostico } from '../../core/http/con-diagnostico';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { CicloDeExportacion } from './ciclo-de-exportacion';
import { DatosDelRegistro, DocumentoDelErp, RegistrarDocumento } from './registrar-documento';
import { Copiable } from '../../shared/copiable/copiable';
import { abrirDialogo } from '../../shared/dialogo/abrir-dialogo';
import { hasta, PUNTOS_DE_CORTE } from '../../shared/medidas/medidas';
import { Cargando } from '../../shared/cargando/cargando';
import { justificar } from '../../shared/dialogo-con-justificacion/dialogo-con-justificacion';
import { DescargaArchivoService } from '../../core/descargas/descarga-archivo';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { Alerta } from '../../shared/alerta/alerta';
import { nombreDelCorte } from '../../shared/formato/formatos';
import { CortesConocidos } from '../../core/marco/cortes-conocidos';
import { AntesDeGenerar } from './antes-de-generar';
import { DatosDeLaGeneracion, GenerarArchivo } from './generar-archivo';

/** Qué estados admiten cada acción (EST-07; AP-228). */
const SE_ENTREGA: EstadoDeExportacion[] = ['GENERADA'];
const SE_CONTABILIZA_O_RECHAZA: EstadoDeExportacion[] = ['DEPOSITADA'];
const SE_ANULA: EstadoDeExportacion[] = ['GENERADA', 'DEPOSITADA', 'FALLIDA'];

/** El paso que sigue de cada archivo, en palabras (N11). */
const SIGUIENTE_PASO: Record<EstadoDeExportacion, string> = {
  GENERADA: 'Descargarlo, importarlo en el ERP y marcarlo como entregado',
  DEPOSITADA: 'Registrar el documento que dio el ERP, o su rechazo',
  FALLIDA: 'Anularlo, para volver a exportar sus vales',
  CONTABILIZADA: 'Ninguno: el ERP ya lo contabilizó',
  ANULADA: 'Ninguno: está anulado',
};

/**
 * SCR-013: el archivo al ERP de un corte (HU-043 a HU-046). Primero, los archivos del corte con su
 * siguiente paso (EST-07); generar uno nuevo va en su ventana, con la vista previa y el control contable (N11). Solo la plantilla de cuentas por cobrar
 * (AP-228); el modo piloto no está disponible.
 */
@Component({
  selector: 'conc-exportacion',
  imports: [
    Alerta,
    AntesDeGenerar,
    Copiable,
    Cargando,
    CicloDeExportacion,
    TarjetaDeDiagnostico,
    AccionesDeFila,
    EstadoVacio,
    EtiquetaDeEstado,
    FechaPipe,
    ImportePipe,
    Icono,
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
  private readonly descargas = inject(DescargaArchivoService);
  /**
   * El auditor consulta sin actuar (AP-417, AP-425): ve las validaciones y los archivos con su estado; no genera,
   * entrega, registra ni anula, y no ve la vista previa ni la descarga, que el servidor reserva a quien opera.
   */
  protected readonly soloConsulta = !inject(Sesion).tieneRol(OPERAN);
  /**
   * Por debajo de 1024 px la exportación no se ofrece (RESPONSIVE_DESIGN §3; UXS-12): se consultan las validaciones y
   * los archivos, y se descargan, pero no se genera ni se cambia el estado de un archivo.
   */
  protected readonly fueraDelEscritorio = toSignal(
    inject(BreakpointObserver)
      .observe(hasta(PUNTOS_DE_CORTE.amplio))
      .pipe(map((estado) => estado.matches)),
    { initialValue: false },
  );
  /** Con el corte cerrado solo se consulta y se descarga (F46 del cierre). */
  protected readonly cerrado = corteCerrado();
  /** Si se puede actuar: quien opera, con el corte sin cerrar y en un equipo de escritorio. */
  protected readonly actua = computed(() => !this.soloConsulta && !this.cerrado() && !this.fueraDelEscritorio());

  /** El corte de la ruta {@code exportacion/:corteId}. */
  readonly corteId = input.required<string>();

  protected readonly corte = computed(() => Number(this.corteId()));
  protected readonly opciones = signal<OpcionesDeExportacion | null>(null);
  protected readonly lista = signal<ExportacionDeLaApi[]>([]);
  protected readonly error = signal<Diagnostico | null>(null);
  /** Las opciones y los archivos ya llegaron: antes, el esqueleto de las validaciones. */
  protected readonly cargado = signal(false);
  /** El archivo que se descarga y el error de una descarga, junto a su archivo. */
  protected readonly descargando = signal<number | null>(null);
  protected readonly errorDeDescarga = signal<{ id: number; diagnostico: Diagnostico; enElAviso: boolean } | null>(null);
  /** Los archivos con un paso pendiente, según el servidor: descargarlos y entregarlos, o anular los rechazados (N06). */
  protected readonly porEntregar = computed(() => this.lista().filter((archivo) => this.seEntrega(archivo)));
  protected readonly rechazados = computed(() => this.lista().filter((archivo) => archivo.estado === 'FALLIDA'));
  /** Se hizo en esta visita: la alerta se anuncia; si ya estaba al entrar, no. */
  protected readonly recienGenerado = signal(false);
  protected readonly recienRechazado = signal(false);


  protected readonly siguientePaso = SIGUIENTE_PASO;
  /** El corte abierto, para el encabezado de la ventana. */
  private readonly cortesConocidos = inject(CortesConocidos);

  async ngOnInit(): Promise<void> {
    await this.cargar();
  }

  /**
   * Las transiciones que admite el estado del archivo (EST-07): el paso que sigue, a la vista, y las demás en «Más
   * acciones» (UXI-26; DESIGN.md, Tablas financieras, regla 6).
   */
  protected accionesDe(exportacion: ExportacionDeLaApi): { principal: AccionDeFila | null; demas: AccionDeFila[] } {
    if (!this.actua()) {
      return { principal: null, demas: [] };
    }
    let principal: AccionDeFila | null = null;
    const demas: AccionDeFila[] = [];
    if (this.seEntrega(exportacion)) {
      principal = { texto: 'Marcar entregado', ejecutar: () => void this.entregar(exportacion) };
    }
    if (this.seContabilizaORechaza(exportacion)) {
      principal = { texto: 'Registrar documento', ejecutar: () => void this.registrarDocumento(exportacion) };
      demas.push({ texto: 'Registrar rechazo', ejecutar: () => void this.registrarRechazo(exportacion) });
    }
    if (exportacion.estado === 'FALLIDA') {
      // Rechazado por el ERP: anularlo es lo único que queda, así que va a la vista
      principal = { texto: 'Anular', ejecutar: () => void this.anular(exportacion) };
    } else if (this.seAnula(exportacion)) {
      demas.push({ texto: 'Anular', destructiva: true, ejecutar: () => void this.anular(exportacion) });
    }
    return { principal, demas };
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

  /** La descarga con su nombre; si falla, se explica donde se pidió: junto al archivo o en su aviso (UXA-21). */
  protected async descargar(exportacion: ExportacionDeLaApi, enElAviso = false): Promise<void> {
    this.descargando.set(exportacion.id);
    this.errorDeDescarga.set(null);
    try {
      await this.descargas.descargar(this.exportaciones.rutaDelArchivo(exportacion.id), exportacion.nombre);
    } catch (error) {
      this.errorDeDescarga.set({ id: exportacion.id, diagnostico: diagnosticoDe(error), enElAviso });
    } finally {
      this.descargando.set(null);
    }
  }

  /** La ventana ya es la confirmación: no abre otra (N11). */
  protected async generar(): Promise<void> {
    const opciones = this.opciones();
    if (!opciones) {
      return;
    }
    const corte = this.cortesConocidos.delCorte(this.corteId());
    const generado = await abrirDialogo<GenerarArchivo, DatosDeLaGeneracion, true>(this.dialogo, GenerarArchivo, 'grande', {
      corteId: this.corte(),
      corte: corte ? `${corte.liquidador} · ${nombreDelCorte(corte)}` : null,
      opciones,
    });
    if (generado) {
      this.recienGenerado.set(true);
      await this.despuesDeActuar();
    }
  }

  /** Entregado no tiene vuelta atrás: se confirma (CUI-29). */
  protected async entregar(exportacion: ExportacionDeLaApi): Promise<void> {
    const hecho = await confirmar(this.dialogo, {
      titulo: 'Marcar el archivo como entregado',
      consecuencia: `${exportacion.nombre} queda entregado al ERP. Después solo se puede registrar su documento o su rechazo.`,
      accion: 'Marcar entregado',
      guardar: async () => {
        await conDiagnostico(this.exportaciones.entregada(exportacion.id));
      },
    });
    if (hecho) {
      this.avisos.exito(`${exportacion.nombre} marcado como entregado al ERP.`);
      await this.despuesDeActuar();
    }
  }

  protected async registrarDocumento(exportacion: ExportacionDeLaApi): Promise<void> {
    const documento = await abrirDialogo<RegistrarDocumento, DatosDelRegistro, DocumentoDelErp>(this.dialogo, RegistrarDocumento, 'mediano', {
      archivo: exportacion.nombre,
      guardar: async ({ numeroDocumentoErp, fechaImportacion }) => {
        await conDiagnostico(this.exportaciones.documento(exportacion.id, numeroDocumentoErp, fechaImportacion));
      },
    });
    if (documento) {
      this.avisos.exito(`${exportacion.nombre} contabilizado con el documento ${documento.numeroDocumentoErp}.`);
      await this.despuesDeActuar();
    }
  }

  /** Registrar el rechazo del ERP con el diálogo común con justificación (UXC-10), con los textos de siempre. */
  protected async registrarRechazo(exportacion: ExportacionDeLaApi): Promise<void> {
    const detalle = await justificar(this.dialogo, {
      titulo: 'Registrar el rechazo del ERP',
      sobretitulo: exportacion.nombre,
      consecuencia: 'El archivo queda rechazado. Para volver a exportar sus vales, anúlelo después.',
      accion: 'Registrar',
      destructiva: true,
      etiqueta: 'Qué dijo el ERP',
      largo: 1000,
      guardar: async (texto) => {
        try {
          await firstValueFrom(this.exportaciones.rechazada(exportacion.id, texto));
        } catch (error) {
          throw diagnosticoDe(error);
        }
      },
    });
    if (detalle === null) {
      return;
    }
    this.recienRechazado.set(true);
    await this.despuesDeActuar();
  }

  /** Anular con el diálogo común con justificación y la casilla de que el ERP no lo importó (UXC-10). */
  protected async anular(exportacion: ExportacionDeLaApi): Promise<void> {
    const motivo = await justificar(this.dialogo, {
      titulo: 'Anular el archivo',
      sobretitulo: exportacion.nombre,
      consecuencia: 'Sus vales vuelven a conciliados y se pueden exportar en un archivo nuevo. Queda quién y por qué.',
      accion: 'Anular',
      destructiva: true,
      casilla: {
        texto: 'Confirmo que el ERP no importó este archivo',
        siFalta: 'Confirme que el ERP no lo importó para poder anularlo.',
      },
      guardar: async (texto) => {
        try {
          await firstValueFrom(this.exportaciones.anular(exportacion.id, texto));
        } catch (error) {
          throw diagnosticoDe(error);
        }
      },
    });
    if (motivo === null) {
      return;
    }
    this.avisos.exito(`${exportacion.nombre} anulado: sus vales se pueden exportar otra vez.`);
    await this.despuesDeActuar();
  }

  private async despuesDeActuar(): Promise<void> {
    this.error.set(null);
    await this.cargar();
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
    } finally {
      this.cargado.set(true);
    }
  }
}
