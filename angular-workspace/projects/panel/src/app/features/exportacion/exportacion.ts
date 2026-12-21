import { AccionDeFila, AccionesDeFila } from '../../shared/acciones-de-fila/acciones-de-fila';
import { confirmar } from '../../shared/confirmacion/confirmacion';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Icono } from '../../shared/icono/icono';
import { Avisos } from '../../core/avisos/avisos';
import { formatearImporte } from '../../shared/formato/formatos';
import { BreakpointObserver } from '@angular/cdk/layout';
import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { RouterLink } from '@angular/router';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { map } from 'rxjs';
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
import { CicloDeExportacion } from './ciclo-de-exportacion';
import { DatosDelRegistro, DocumentoDelErp, RegistrarDocumento } from './registrar-documento';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { aFechaDeLaApi, proveerFechas } from '../../core/fechas/fechas';
import { contextoDelCorte, CortesConocidos, tituloConLiquidador } from '../../core/marco/cortes-conocidos';
import { Copiable } from '../../shared/copiable/copiable';
import { abrirDialogo } from '../../shared/dialogo/abrir-dialogo';
import { hasta, PUNTOS_DE_CORTE } from '../../shared/medidas/medidas';
import { CifraDelControl, Control } from '../../shared/control/control';
import { Cargando } from '../../shared/cargando/cargando';
import { justificar } from '../../shared/dialogo-con-justificacion/dialogo-con-justificacion';
import { DescargaArchivoService } from '../../core/descargas/descarga-archivo';
import { formatearFecha } from '../../shared/formato/formatos';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';

/** Qué estados admiten cada acción (EST-07; AP-228). */
const SE_ENTREGA: EstadoDeExportacion[] = ['GENERADA'];
const SE_CONTABILIZA_O_RECHAZA: EstadoDeExportacion[] = ['DEPOSITADA'];
const SE_ANULA: EstadoDeExportacion[] = ['GENERADA', 'DEPOSITADA', 'FALLIDA'];

/**
 * Las reglas del archivo por su nombre, y no por su código (UXC-36; UXI-11). Son las que comprueba el servidor antes de
 * generar; una que no esté aquí sale con su código, de reserva.
 */
const NOMBRES_DE_LAS_REGLAS: Record<string, string> = {
  PLANTILLA: 'la plantilla es la de cuentas por cobrar',
  CORTE_ABIERTO: 'el corte está abierto',
  SIN_CORRIDA_EN_CURSO: 'ninguna corrida en curso en el corte',
  CORRIDA_COMPLETADA: 'el corte está conciliado desde su última preparación',
  BANCO_LISTO: 'el estado de cuenta está decidido',
  CORRIDA_CUADRA: 'la última corrida cuadra al centavo',
  ERRORES_ABIERTOS: 'sin errores abiertos, o se exporta solo lo conciliado',
  HAY_QUE_EXPORTAR: 'hay vales conciliados por exportar',
  ARCHIVO_VALIDO: 'el archivo cumple su formato',
};

function nombreDeLaRegla(codigo: string): string {
  return NOMBRES_DE_LAS_REGLAS[codigo] ?? codigo;
}

/** Una condición de «Antes de generar», con lo que bloquea primero (UXS-12). */
export interface CondicionAntesDeGenerar {
  clase: 'no-cumple' | 'aviso' | 'cumple' | 'informacion';
  icono: 'cruz' | 'alerta' | 'verificacion' | 'lupa';
  etiqueta: string | null;
  texto: string;
  enlace?: { texto: string; ruta: (string | number)[] };
}

const ORDEN_DE_LAS_CONDICIONES: CondicionAntesDeGenerar['clase'][] = ['no-cumple', 'aviso', 'cumple', 'informacion'];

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
    Control,
    Cargando,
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
  /** Si se puede actuar: quien opera, en un equipo de escritorio. */
  protected readonly actua = computed(() => !this.soloConsulta && !this.fueraDelEscritorio());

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
  /** Qué se está haciendo, para el texto del botón mientras trabaja: la vista previa o la generación. */
  protected readonly haciendo = signal<'vista-previa' | 'generar' | null>(null);
  /** Las opciones y los archivos ya llegaron: antes, el esqueleto de las validaciones. */
  protected readonly cargado = signal(false);
  /** El archivo que se descarga y el error de una descarga, junto a su archivo. */
  protected readonly descargando = signal<number | null>(null);
  protected readonly errorDeDescarga = signal<{ id: number; diagnostico: Diagnostico } | null>(null);
  /** El error de una acción sobre un archivo, junto a él. */
  protected readonly errorDelArchivo = signal<{ id: number; diagnostico: Diagnostico } | null>(null);

  constructor() {
    // La vista previa es de una fecha y de un modo: si cambian, ya no vale y se vuelve a pedir
    this.formulario.valueChanges.pipe(takeUntilDestroyed()).subscribe(() => this.vistaPrevia.set(null));
  }

  /** «Antes de generar», con lo que bloquea arriba, después los avisos y al final lo que se cumple (UXS-12). */
  protected readonly condiciones = computed<CondicionAntesDeGenerar[]>(() => {
    const condiciones: CondicionAntesDeGenerar[] = [];
    const datos = this.opciones();
    if (datos) {
      if (datos.erroresPendientes === 0) {
        condiciones.push({ clase: 'cumple', icono: 'verificacion', etiqueta: 'Cumple:', texto: 'el corte no tiene errores abiertos' });
      } else {
        const parcial = this.parcial();
        const errores = datos.erroresPendientes === 1 ? '1 error abierto' : `${datos.erroresPendientes} errores abiertos`;
        condiciones.push({
          clase: parcial ? 'aviso' : 'no-cumple',
          icono: parcial ? 'alerta' : 'cruz',
          etiqueta: parcial ? 'Aviso:' : 'No cumple:',
          texto: errores + (parcial ? '; no entran en el archivo' : ''),
          enlace: { texto: 'Ver los errores', ruta: ['/cortes', this.corte(), 'errores'] },
        });
      }
      if (datos.debilesPendientes === 0) {
        condiciones.push({ clase: 'cumple', icono: 'verificacion', etiqueta: 'Cumple:', texto: 'no quedan cruces débiles por confirmar' });
      } else {
        const debiles = datos.debilesPendientes === 1 ? 'cruce débil sin confirmar' : 'cruces débiles sin confirmar';
        condiciones.push({
          clase: 'aviso',
          icono: 'alerta',
          etiqueta: 'Aviso:',
          texto: `${datos.debilesPendientes} ${debiles}; no entran en el archivo`,
          enlace: { texto: 'Confirmar los cruces', ruta: ['/cortes', this.corte(), 'cruces'] },
        });
      }
    }
    const vista = this.vistaPrevia();
    if (vista) {
      for (const validacion of vista.validaciones) {
        condiciones.push({
          clase: validacion.ok ? 'cumple' : 'no-cumple',
          icono: validacion.ok ? 'verificacion' : 'cruz',
          etiqueta: validacion.ok ? 'Cumple:' : 'No cumple:',
          texto: nombreDeLaRegla(validacion.regla) + (validacion.ok ? '' : ` — ${validacion.detalle}`),
        });
      }
    } else {
      condiciones.push({ clase: 'informacion', icono: 'lupa', etiqueta: null, texto: 'Las reglas del archivo se comprueban al ver la vista previa.' });
    }
    // Orden estable: dentro de cada clase, el orden de siempre
    return condiciones
      .map((condicion, indice) => ({ condicion, indice }))
      .sort(
        (a, b) =>
          ORDEN_DE_LAS_CONDICIONES.indexOf(a.condicion.clase) - ORDEN_DE_LAS_CONDICIONES.indexOf(b.condicion.clase) ||
          a.indice - b.indice,
      )
      .map(({ condicion }) => condicion);
  });

  /** El control contable de la vista previa, con las cifras del servidor tal cual (UXC-25; RNF-075). */
  protected readonly cifrasDelControl = computed<CifraDelControl[]>(() => {
    const control = this.vistaPrevia()?.control;
    if (!control) {
      return [];
    }
    return [
      { etiqueta: 'Total del liquidador', valor: formatearImporte(control.banco) },
      { etiqueta: 'Cuentas por cobrar del archivo', valor: formatearImporte(control.cxc) },
      { etiqueta: 'Resto (vales que no se exportan ahora)', valor: formatearImporte(control.erroresMasSobrantes) },
      { etiqueta: 'Diferencias aceptadas con el importe del ERP', valor: formatearImporte(control.diferenciasAceptadas) },
    ];
  });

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

  /**
   * Las transiciones que admite el estado del archivo (EST-07): el paso que sigue, a la vista, y las demás en «Más
   * acciones» (UXI-26; DESIGN.md, Tablas financieras, regla 6).
   */
  protected accionesDe(exportacion: ExportacionDeLaApi): { principal: AccionDeFila | null; demas: AccionDeFila[] } {
    if (!this.actua()) {
      return { principal: null, demas: [] };
    }
    const deshabilitada = this.enviando();
    let principal: AccionDeFila | null = null;
    const demas: AccionDeFila[] = [];
    if (this.seEntrega(exportacion)) {
      principal = { texto: 'Marcar entregado', deshabilitada, ejecutar: () => void this.entregar(exportacion) };
    }
    if (this.seContabilizaORechaza(exportacion)) {
      principal = { texto: 'Registrar documento', deshabilitada, ejecutar: () => void this.registrarDocumento(exportacion) };
      demas.push({ texto: 'Registrar rechazo', deshabilitada, ejecutar: () => void this.registrarRechazo(exportacion) });
    }
    if (this.seAnula(exportacion)) {
      demas.push({ texto: 'Anular', destructiva: true, deshabilitada, ejecutar: () => void this.anular(exportacion) });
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

  /** La descarga con su nombre; si falla, se explica junto al archivo (UXA-21). */
  protected async descargar(exportacion: ExportacionDeLaApi): Promise<void> {
    this.descargando.set(exportacion.id);
    this.errorDeDescarga.set(null);
    try {
      await this.descargas.descargar(this.exportaciones.rutaDelArchivo(exportacion.id), exportacion.nombre);
    } catch (error) {
      this.errorDeDescarga.set({ id: exportacion.id, diagnostico: diagnosticoDe(error) });
    } finally {
      this.descargando.set(null);
    }
  }

  protected async previsualizar(): Promise<void> {
    if (!this.fechaValida()) {
      return;
    }
    this.haciendo.set('vista-previa');
    await this.hacer(null, async () => {
      this.vistaPrevia.set(
        await firstValueFrom(
          this.exportaciones.previsualizar(this.corte(), aFechaDeLaApi(this.fechaContable.value), this.confirmarParcial.value),
        ),
      );
    });
    this.haciendo.set(null);
  }

  /**
   * Generar pide confirmación con la fecha contable, lo que hay por exportar y, si se vio, el control de la vista previa,
   * con las cifras del servidor (UXS-12).
   */
  protected async generar(): Promise<void> {
    if (!this.fechaValida()) {
      return;
    }
    const vista = this.vistaPrevia();
    const resumen = [
      { etiqueta: 'Fecha contable', valor: formatearFecha(aFechaDeLaApi(this.fechaContable.value)) },
      ...(this.opciones()?.plantillas ?? []).map((plantilla) => ({
        etiqueta: `Por exportar en ${plantilla.plantilla}`,
        valor: `${plantilla.lineas} líneas · ${formatearImporte(plantilla.total)}`,
      })),
      {
        etiqueta: 'Control contable',
        valor: vista ? (vista.control.cuadra ? 'Cuadra al centavo' : 'No cuadra') : 'Sin vista previa',
      },
    ];
    const confirmada = await confirmar(this.dialogo, {
      titulo: 'Generar el archivo para el ERP',
      consecuencia: this.confirmarParcial.value
        ? 'Se genera con lo conciliado; los errores abiertos no entran en el archivo.'
        : 'Se genera con lo conciliado del corte.',
      accion: 'Generar',
      resumen,
    });
    if (!confirmada) {
      return;
    }
    this.haciendo.set('generar');
    await this.hacer(null, async () => {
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
    this.haciendo.set(null);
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
    await this.hacer(exportacion, async () => {
      await firstValueFrom(this.exportaciones.entregada(exportacion.id));
      this.avisos.exito(`${exportacion.nombre} marcado como entregado al ERP.`);
    });
  }

  protected async registrarDocumento(exportacion: ExportacionDeLaApi): Promise<void> {
    const documento = await abrirDialogo<RegistrarDocumento, DatosDelRegistro, DocumentoDelErp>(this.dialogo, RegistrarDocumento, 'mediano', {
      archivo: exportacion.nombre,
    });
    if (!documento) {
      return;
    }
    await this.hacer(exportacion, async () => {
      await firstValueFrom(
        this.exportaciones.documento(exportacion.id, documento.numeroDocumentoErp, documento.fechaImportacion),
      );
      this.avisos.exito(`${exportacion.nombre} contabilizado con el documento ${documento.numeroDocumentoErp}.`);
    });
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
    this.avisos.exito(`${exportacion.nombre} rechazado por el ERP. Anúlelo para volver a exportar sus vales.`);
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
    this.errorDelArchivo.set(null);
    await this.cargar();
  }

  private fechaValida(): boolean {
    if (this.fechaContable.invalid) {
      this.fechaContable.markAsTouched();
      return false;
    }
    return true;
  }

  /** Una acción: si es sobre un archivo, su error se explica junto a él; si no, en la pantalla. */
  private async hacer(exportacion: ExportacionDeLaApi | null, accion: () => Promise<void>): Promise<void> {
    this.enviando.set(true);
    this.errorDelArchivo.set(null);
    try {
      await accion();
      this.error.set(null);
      await this.cargar();
    } catch (error) {
      if (exportacion) {
        this.errorDelArchivo.set({ id: exportacion.id, diagnostico: diagnosticoDe(error) });
      } else {
        this.error.set(diagnosticoDe(error));
      }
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
    } finally {
      this.cargado.set(true);
    }
  }
}
