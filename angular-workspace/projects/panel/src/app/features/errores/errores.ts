import { Cargando } from '../../shared/cargando/cargando';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { estadoLegible } from '../../shared/estado/catalogo-de-estados';
import { lineaDeFiltros } from '../../shared/estado-vacio/estado-vacio';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { afterNextRender, Component, computed, effect, ElementRef, inject, Injector, input, OnInit, signal, untracked, viewChild } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import {
  AccionDeError,
  ErrorDeConciliacion,
  Pagina,
  Progreso,
  RastroDeError,
  ResultadoDeAcciones,
  ResumenDeErrores,
} from '../../core/api/contrato';
import { CortesApi } from '../../core/api/cortes-api';
import { ErroresApi } from '../../core/api/errores-api';
import { conDiagnostico } from '../../core/http/con-diagnostico';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { AceptarDiferencia } from './aceptar-diferencia';
import { ConciliarVariasLineas } from './conciliar-varias-lineas';
import { RastroDelError } from './rastro-del-error';
import { OpcionDeFiltro } from '../../shared/chips-de-filtro/chips-de-filtro';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { PanelLateral } from '../../shared/panel-lateral/panel-lateral';
import { NavegacionDePanel, vecinosDe } from '../../shared/navegacion-de-panel/navegacion-de-panel';
import { FormularioDelPaso } from '../../shared/paso-de-decision/paso-de-decision';
import { SalidaConfirmable } from '../../core/marco/salida-confirmable';
import { Paginacion, TAMANOS_DE_PAGINA } from '../../shared/paginacion/paginacion';
import { enColaEnPalabras } from '../../shared/formato/cola';
import { confirmar } from '../../shared/confirmacion/confirmacion';
import { ProgresoService, Seguimiento } from '../../core/progreso/progreso';
import { Alerta } from '../../shared/alerta/alerta';
import { BarraDeSeleccion } from '../../shared/barra-de-seleccion/barra-de-seleccion';
import { justificar } from '../../shared/dialogo-con-justificacion/dialogo-con-justificacion';
import { escribirLista, EsquemaDeLista, leerLista } from '../../shared/estado-de-lista/estado-de-lista';
import { formatearImporte, importesLegibles } from '../../shared/formato/formatos';
import { FilaNoHecha, ResultadoDeLote } from '../../shared/resultado-de-lote/resultado-de-lote';
import { GrupoDeLista, TarjetasDeGrupo } from '../../shared/tarjetas-de-grupo/tarjetas-de-grupo';
import { CorteActual, corteCerrado } from '../corte/corte-actual';
import { ImportesLegiblesPipe } from '../../shared/formato/importes-legibles-pipe';
import { Proceso } from '../../shared/proceso/proceso';
import { Importe } from '../../shared/importe/importe';
import { AccionDeFila, AccionesDeFila } from '../../shared/acciones-de-fila/acciones-de-fila';
import { Densidad, DensidadDeTablas } from '../../shared/densidad/densidad';
import { Filtros } from '../../shared/filtros/filtros';


/** Los estados del error en el orden del filtro; el nombre sale del catálogo único (CUI-22). */
const ESTADOS_DEL_ERROR = ['ABIERTO', 'EN_INVESTIGACION', 'EN_REPROCESO', 'RESUELTO_MATCH', 'RESUELTO_SOBRANTE', 'DESCARTADO'];

/**
 * El motivo, el estado y la página en la dirección (UXD-24; UX-04 UXT-03): «Atrás» y recargar los devuelven como estaban.
 * Lo que no se reconoce se ignora (DEC-014).
 */
const LISTA_EN_LA_DIRECCION = {
  motivo: { tipo: 'patron', parametro: 'motivo', patron: /^[A-Z][A-Z0-9_]{0,59}$/ },
  estado: { tipo: 'patron', parametro: 'estado', patron: new RegExp(`^(${ESTADOS_DEL_ERROR.join('|')})$`) },
  tamano: { tipo: 'numero', parametro: 'size', opciones: TAMANOS_DE_PAGINA },
  pagina: { tipo: 'pagina', parametro: 'page' },
} as const satisfies EsquemaDeLista;

/** Las decisiones que se toman dentro del rastro (M07). */
type DecisionEnElRastro = 'ACEPTAR_AJUSTE' | 'CONCILIAR_VARIAS_LINEAS';

/** Cómo se dice el resultado de cada acción sobre los errores (UXC-29). */
const RESULTADO_DE_LA_ACCION: Record<AccionDeError, string> = {
  DESCARTAR: 'Errores descartados:',
  MARCAR_INVESTIGACION: 'Errores tomados para investigar:',
  DERIVAR_SOBRANTE: 'Errores derivados a sobrante:',
} as Record<AccionDeError, string>;

/**
 * Las acciones del diseño que aún no se pueden aplicar, y por qué (AP-223). «Corregir el voucher» no está: los datos
 * recibidos no se corrigen aquí, sino en AX (AP-262, AP-273).
 */
const NO_DISPONIBLES = [
  { accion: 'Reclasificar a otro liquidador', porQue: 'falta definir qué asiento contable implica' },
];

/**
 * SCR-008: los errores de un corte agrupados por motivo, con su diagnóstico y su acción sugerida; descartar con
 * justificación, tomar para investigar y reprocesar solo lo pendiente (HU-036 a HU-038; AP-223).
 */
@Component({
  selector: 'conc-errores',
  imports: [
    MatProgressBarModule,
    AccionesDeFila,
    Densidad,
    Filtros,
    Importe,
    Proceso,
    ImportesLegiblesPipe,
    Alerta,
    BarraDeSeleccion,
    ResultadoDeLote,
    TarjetasDeGrupo,
    Paginacion,
    Encabezado,
    PanelLateral,
    NavegacionDePanel,
    AceptarDiferencia,
    ConciliarVariasLineas,
    RastroDelError,
    TarjetaDeDiagnostico,
    Cargando,
    EstadoVacio,
    EtiquetaDeEstado,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatSelectModule,
    ReactiveFormsModule,
    ],
  templateUrl: './errores.html',
  styleUrl: './errores.scss',
})
export class Errores implements OnInit, SalidaConfirmable {
  private readonly cortes = inject(CortesApi);
  private readonly erroresApi = inject(ErroresApi);
  private readonly sesion = inject(Sesion);
  private readonly dialogo = inject(MatDialog);
  private readonly ruta = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly inyector = inject(Injector);
  private readonly elemento = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly progresoService = inject(ProgresoService);
  /** El corte compartido del espacio del corte: tras tratar errores, sus contadores se actualizan (NAV-2). */
  private readonly corteActual = inject(CorteActual, { optional: true });
  private readonly enLaDireccion = leerLista(this.ruta.snapshot.queryParamMap, LISTA_EN_LA_DIRECCION);
  /** Las filas por página, en la dirección (N10). */
  protected readonly tamanos = TAMANOS_DE_PAGINA;
  private readonly tamano = signal(this.enLaDireccion.tamano);
  /** La página que se pidió en la dirección, para la primera lectura. */
  private paginaPedida = this.enLaDireccion.pagina;

  /** El corte de la ruta {@code errores/:corteId}. */
  readonly corteId = input.required<string>();
  /** El error cuyo rastro se abre al entrar, desde «Ir al error» del detalle de un voucher (SCR-007; AP-302). */
  readonly rastro = input<string>();

  protected readonly corte = computed(() => Number(this.corteId()));
  protected readonly resumen = signal<ResumenDeErrores | null>(null);
  protected readonly motivo = signal<string | null>(this.enLaDireccion.motivo);
  /** El nombre del motivo filtrado, como lo dice el catálogo, y no su código (AP-271). */
  protected readonly nombreDelMotivo = computed(() => {
    const codigo = this.motivo();
    return this.resumen()?.porMotivo.find((grupo) => grupo.motivo === codigo)?.etiqueta ?? codigo;
  });
  /** El estado elegido; vacío es «Todos los estados», que la lista muestra (con `null`, `mat-select` quedaría en blanco). */
  protected readonly estado = new FormControl(this.enLaDireccion.estado ?? '', { nonNullable: true });
  /** El estado aplicado, como señal, para los chips de los filtros. */
  private readonly estadoElegido = signal(this.estado.value);
  protected readonly densidad = inject(DensidadDeTablas);
  /** Los filtros aplicados, en palabras, en el orden en que `quitarFiltro` los quita (UXI-08). */
  private readonly aplicados = computed(() => {
    const estado = this.estadoElegido();
    return [
      ...(this.motivo() === null ? [] : [{ clave: 'motivo' as const, texto: `Motivo: ${this.nombreDelMotivo()}` }]),
      ...(estado ? [{ clave: 'estado' as const, texto: `Estado: ${estadoLegible('error', estado).etiqueta}` }] : []),
    ];
  });
  protected readonly activos = computed(() => this.aplicados().map((aplicado) => aplicado.texto));
  /** Los estados como chips, sin conteo: el backend no lo da por estado (C6). */
  protected readonly opcionesDeEstado: OpcionDeFiltro[] = [
    { valor: '', texto: 'Todos los estados' },
    ...ESTADOS_DEL_ERROR.map((valor) => ({ valor, texto: estadoLegible('error', valor).etiqueta })),
  ];
  /** El rastro que se está mirando en el panel lateral, y de qué error es. */
  protected readonly rastroAbierto = signal<RastroDeError | null>(null);
  protected readonly errorDelRastro = signal<number | null>(null);
  private turnoDelRastro = 0;
  /** El que pide la dirección al llegar: hasta que se abra, sigue en ella. */
  private rastroPorAbrir: number | null = null;
  /** La decisión en curso dentro del rastro, con la fila sobre la que se decide. */
  protected readonly paso = signal<{ accion: DecisionEnElRastro; fila: ErrorDeConciliacion } | null>(null);
  private readonly formularioDelPaso = viewChild<FormularioDelPaso>('formularioDelPaso');
  /** Lo que se acaba de decidir, en palabras: el panel lo dice con el rastro al día. */
  protected readonly hecho = signal<string | null>(null);
  /** El índice que tenía el error recién tratado: si sale de la lista, por ahí se sigue. */
  private readonly lugarDelTratado = signal<number | null>(null);
  protected readonly pagina = signal<Pagina<ErrorDeConciliacion> | null>(null);
  /** El error anterior y el siguiente al del rastro, en la página visible (M08). */
  protected readonly vecinos = computed(() =>
    vecinosDe(this.pagina()?.content ?? [], (fila) => fila.id === this.errorDelRastro(), this.lugarDelTratado()),
  );
  /** La fila del error del rastro, si está en la página: sus acciones van al pie del panel (F15, AP-476). */
  protected readonly filaDelRastro = computed(
    () => this.pagina()?.content.find((fila) => fila.id === this.errorDelRastro()) ?? null,
  );
  /**
   * El título del rastro lleva su identificador, el vale, y su motivo; «Rastro del error» va de sobretítulo (DESIGN.md,
   * Paneles laterales · Anatomía; F14, AP-476). El vale, del rastro o de su fila; sin él, solo el motivo.
   */
  protected readonly tituloDelRastro = computed(() => {
    const rastro = this.rastroAbierto();
    if (!rastro) {
      return '';
    }
    const vale = rastro.comparacion?.vale.voucher ?? this.filaDelRastro()?.voucher ?? null;
    return vale ? `Vale ${vale} · ${rastro.error.etiqueta}` : rastro.error.etiqueta;
  });
  protected readonly error = signal<Diagnostico | null>(null);
  /**
   * La lista se carga aparte del resumen (F4 de la fase 04, AP-476): mientras llega, su esqueleto; si falla, su error en
   * su sitio, con «Volver a intentar» que recarga solo la lista; al cambiar de filtro o de página, la que se ve se queda,
   * atenuada, con una barra arriba (DESIGN.md, Estados de carga).
   */
  protected readonly cargandoLaLista = signal(false);
  protected readonly errorDeLaLista = signal<Diagnostico | null>(null);
  /** Con el corte cerrado solo se consulta (F46 del cierre). */
  protected readonly cerrado = corteCerrado();
  private readonly operaPorRol = this.sesion.tieneRol(OPERAN);
  protected readonly puedeOperar = computed(() => this.operaPorRol && !this.cerrado());
  protected readonly seleccion = signal<ReadonlySet<number>>(new Set());
  /** El resultado de la última acción, fila por fila (UXC-29). */
  protected readonly lote = signal<{ accion: string; hechas: number; elegidas: number; noHechas: FilaNoHecha[] } | null>(null);
  /** El error de una acción sobre una fila, junto a ella (UXS-08). */
  protected readonly errorDeFila = signal<{ errorId: number; diagnostico: Diagnostico } | null>(null);
  /** El error de «Tomar» desde el pie del rastro, dentro del panel. */
  protected readonly errorDelPanel = signal<Diagnostico | null>(null);
  protected readonly trabajando = signal(false);
  /** El reproceso que se sigue con el servicio común (UX-04 UXT-08), y cuántos errores se reprocesan. */
  private readonly seguimiento = signal<{ datos: Seguimiento; cuantos: number } | null>(null);
  protected readonly reproceso = computed(() => {
    const actual = this.seguimiento();
    return actual ? { avance: actual.datos.avance(), cuantos: actual.cuantos, sinConexion: actual.datos.sinConexion() } : null;
  });
  /** El reproceso que falló: su aviso ofrece volver a reprocesar (UXS-08). */
  protected readonly falloDelReproceso = signal<Progreso | null>(null);
  /** Los motivos como tarjetas de filtro, con la cantidad y el monto del servidor y su acción sugerida (UXC-27). */
  protected readonly grupos = computed<GrupoDeLista[]>(() =>
    (this.resumen()?.porMotivo ?? []).map((grupo) => ({
      valor: grupo.motivo,
      etiqueta: grupo.etiqueta,
      cantidad: grupo.cantidad,
      monto: formatearImporte(grupo.monto),
      sugerencia: grupo.accionSugerida ? `Qué hacer: ${grupo.accionSugerida}` : null,
      pideAccion: grupo.cantidad > 0,
    })),
  );
  /** Las causas de cada motivo, como las da el servidor (AP-405). */
  protected readonly causas = computed(() => (this.resumen()?.porMotivo ?? []).filter((grupo) => grupo.causas.length > 0));
  /** Quien puede ver el archivo para el ERP: el vacío lleva a él (UXS-08; AP-417). */
  protected readonly veElArchivoParaElErp = signal(false);
  /** Si el reproceso espera su turno, en lugar de la barra (SCR-008; AP-391). */
  protected readonly textoDeLaCola = (avance: Progreso): string =>
    `${enColaEnPalabras(avance.posicionEnCola, avance.corriendo)}.`;
  protected readonly noDisponibles = NO_DISPONIBLES;
  /** Los de la página que se pueden tratar: solo ellos se seleccionan. */
  protected readonly tratables = computed(() =>
    (this.pagina()?.content ?? []).filter((fila) => fila.accionesDisponibles.length > 0),
  );
  protected readonly todosElegidos = computed(
    () => this.tratables().length > 0 && this.tratables().every((fila) => this.seleccion().has(fila.id)),
  );

  constructor() {
    this.estado.valueChanges.subscribe(() => void this.verPagina(this.motivo(), 0));
    // Al terminar el reproceso, se dice si falló y se vuelven a leer los errores y el corte
    effect(() => {
      const actual = this.seguimiento();
      const final = actual?.datos.final();
      if (!actual || !final) {
        return;
      }
      untracked(() => {
        this.seguimiento.set(null);
        this.falloDelReproceso.set(final.estado === 'FALLIDA' ? final : null);
        this.trabajando.set(false);
        void this.recargar();
        void this.corteActual?.recargar().catch(() => undefined);
      });
    });
  }

  async ngOnInit(): Promise<void> {
    this.veElArchivoParaElErp.set(this.sesion.tieneRol([...OPERAN, 'AUDITOR']));
    const rastro = Number(this.rastro());
    this.rastroPorAbrir = Number.isSafeInteger(rastro) && rastro > 0 ? rastro : null;
    await this.recargar();
    const pedido = this.rastroPorAbrir;
    this.rastroPorAbrir = null;
    if (pedido !== null) {
      await this.abrirRastro(pedido);
    }
  }


  /** El rastro del error, en el panel lateral junto a la lista (OPA-081; AP-276; rediseño, plan §7). */
  protected verRastro(fila: ErrorDeConciliacion): void {
    this.dejarElPaso(() => void this.abrirRastro(fila.id));
  }

  /** «Anterior», «Siguiente» y «Siguiente error»: el foco se queda en su botón, o en «Cerrar» si desaparece (M08). */
  protected irA(fila: ErrorDeConciliacion, enfocarCerrar = false): void {
    this.dejarElPaso(async () => {
      await this.abrirRastro(fila.id);
      if (enfocarCerrar) {
        this.enfocarEnElPanel('.controles > button');
      }
    });
  }

  /**
   * M07: una decisión sobre el error se toma dentro de su rastro. Desde la fila, el menú o la hoja, abre el panel con el
   * paso; desde el pie del panel, reemplaza sus acciones.
   */
  protected decidir(fila: ErrorDeConciliacion, accion: DecisionEnElRastro): void {
    if (this.errorDelRastro() === fila.id && this.rastroAbierto() !== null) {
      this.hecho.set(null);
      this.errorDelPanel.set(null);
      this.paso.set({ accion, fila });
      return;
    }
    this.dejarElPaso(() => void this.abrirRastro(fila.id, { accion, fila }));
  }

  /** «Cancelar» o Esc: el panel vuelve a sus acciones, con el foco en la que abrió el paso. */
  protected cancelarElPaso(): void {
    const accion = this.paso()?.accion;
    this.paso.set(null);
    this.enfocarEnElPanel(`[data-decision="${accion}"]`);
  }

  /** Se decidió en el paso. */
  protected async alDecidir(mensaje: string): Promise<void> {
    const fila = this.paso()?.fila;
    if (fila) {
      await this.ponerAlDia(fila, mensaje);
    }
  }

  /** La lista, los contadores y el rastro se vuelven a leer, y el panel dice qué se hizo y cuál sigue. */
  private async ponerAlDia(fila: ErrorDeConciliacion, mensaje: string): Promise<void> {
    this.trabajando.set(true);
    this.lote.set(null);
    this.errorDeFila.set(null);
    this.lugarDelTratado.set(this.indiceDe(fila.id));
    try {
      await this.recargar();
      void this.corteActual?.recargar().catch(() => undefined);
      this.rastroAbierto.set(await firstValueFrom(this.erroresApi.rastro(fila.id)));
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.trabajando.set(false);
      this.paso.set(null);
      this.hecho.set(mensaje);
      this.enfocarEnElPanel('[data-siguiente]', true);
    }
  }

  /** Deja el rastro o pasa a otro: si el paso tiene un texto escrito, lo avisa antes. */
  private dejarElPaso(seguir: () => void): void {
    const formulario = this.formularioDelPaso();
    if (formulario) {
      formulario.pedirSalida(seguir);
    } else {
      seguir();
    }
  }

  /** Al cambiar de pantalla con un texto escrito en el paso. Con la sesión cerrada no se pregunta: hay que entrar otra vez. */
  puedeSalir(): boolean | Promise<boolean> {
    const formulario = this.formularioDelPaso();
    if (!formulario?.perderiaTexto() || !this.sesion.usuario()) {
      return true;
    }
    return new Promise((responder) => formulario.pedirSalida(() => responder(true), () => responder(false)));
  }

  private async abrirRastro(errorId: number, paso: { accion: DecisionEnElRastro; fila: ErrorDeConciliacion } | null = null): Promise<void> {
    // Si mientras llega se pide otro, o se cierra, su respuesta ya no se muestra
    const turno = ++this.turnoDelRastro;
    this.errorDeFila.set(null);
    try {
      const rastro = await firstValueFrom(this.erroresApi.rastro(errorId));
      if (turno !== this.turnoDelRastro) {
        return;
      }
      this.lugarDelTratado.set(null);
      this.hecho.set(null);
      this.errorDelPanel.set(null);
      this.errorDelRastro.set(errorId);
      this.rastroAbierto.set(rastro);
      this.paso.set(paso);
      this.escribirElRastro();
    } catch (error) {
      if (turno !== this.turnoDelRastro) {
        return;
      }
      if (this.indiceDe(errorId) >= 0) {
        this.errorDeFila.set({ errorId, diagnostico: diagnosticoDe(error) });
      } else {
        this.error.set(diagnosticoDe(error));
      }
    }
  }

  protected cerrarRastro(): void {
    this.dejarElPaso(() => {
      this.turnoDelRastro++;
      this.paso.set(null);
      this.hecho.set(null);
      this.errorDelPanel.set(null);
      this.rastroAbierto.set(null);
      this.errorDelRastro.set(null);
      this.escribirElRastro();
    });
  }

  /** El error abierto, en la dirección y sin una entrada nueva en el historial (M08): recargar lo devuelve abierto. */
  private escribirElRastro(): void {
    void this.router.navigate([], {
      relativeTo: this.ruta,
      queryParams: { rastro: this.errorDelRastro() },
      queryParamsHandling: 'merge',
      replaceUrl: true,
    });
  }

  /** El foco, a un control del panel cuando ya esté pintado; con `oCerrar`, a «Cerrar» si no está. */
  private enfocarEnElPanel(selector: string, oCerrar = false): void {
    afterNextRender(
      () => {
        const panel = this.elemento.nativeElement.querySelector<HTMLElement>('conc-panel-lateral aside');
        const destino = panel?.querySelector<HTMLElement>(selector) ?? panel?.querySelector<HTMLElement>('.controles > button');
        if (oCerrar && panel) {
          panel.scrollTop = 0;
        }
        destino?.focus({ preventScroll: true });
      },
      { injector: this.inyector },
    );
  }

  /**
   * «Tomar» desde el pie del rastro: no abre ninguna ventana, así que el panel sigue abierto a cualquier ancho (N12). Lo
   * hecho y el error se dicen en él, que puede tapar la lista.
   */
  protected async tomarDesdeElRastro(fila: ErrorDeConciliacion): Promise<void> {
    const usuario = this.sesion.usuario();
    if (!usuario || this.trabajando()) {
      return;
    }
    this.trabajando.set(true);
    this.errorDelPanel.set(null);
    try {
      await firstValueFrom(this.erroresApi.asignar(fila.id, usuario.id));
      await this.ponerAlDia(fila, 'Lo tomó usted: el error queda en investigación.');
    } catch (error) {
      this.errorDelPanel.set(diagnosticoDe(error));
      this.trabajando.set(false);
    }
  }

  /** Si la lista tiene algún filtro: solo entonces un vacío es «sin resultados» (plan de la iteración 2, 1.2). */
  protected hayFiltros(): boolean {
    return this.motivo() !== null || !!this.estado.value;
  }

  /** Los filtros activos en una línea, para el vacío «sin resultados». */
  protected textoDeLosFiltros(): string | null {
    const filtros: string[] = [];
    if (this.motivo() !== null) {
      filtros.push(`motivo «${this.nombreDelMotivo()}»`);
    }
    if (this.estado.value) {
      filtros.push(`estado «${estadoLegible('error', this.estado.value).etiqueta}»`);
    }
    return lineaDeFiltros(filtros);
  }

  protected quitarFiltro(indice: number): void {
    const clave = this.aplicados()[indice]?.clave;
    if (clave === 'motivo') {
      void this.verPagina(null, 0);
    } else if (clave === 'estado') {
      this.estado.setValue('');
    }
  }

  /**
   * La acción a la vista de una fila, la que resuelve el error, y las demás, con «Ver vale», en «Más acciones» (DESIGN.md,
   * Tablas financieras, regla 6). Qué se puede hacer lo dice el servidor. Nulo si no hay nada que tratar.
   */
  protected accionesDe(fila: ErrorDeConciliacion): { principal: AccionDeFila; demas: AccionDeFila[] } | null {
    if (!this.puedeOperar()) {
      return null;
    }
    const posibles: [AccionDeError, string, (fila: ErrorDeConciliacion) => Promise<void>][] = [
      ['ACEPTAR_AJUSTE', 'Aceptar la diferencia', async (elegida) => this.decidir(elegida, 'ACEPTAR_AJUSTE')],
      ['CONCILIAR_VARIAS_LINEAS', 'Conciliar con sus líneas', async (elegida) => this.decidir(elegida, 'CONCILIAR_VARIAS_LINEAS')],
      ['MARCAR_INVESTIGACION', 'Tomar', (elegida) => this.tomar(elegida)],
    ];
    const [principal, ...demas] = posibles
      .filter(([accion]) => fila.accionesDisponibles.includes(accion))
      .map(([, texto, ejecutar]) => ({ texto, deshabilitada: this.trabajando(), ejecutar: () => void ejecutar(fila) }));
    if (!principal) {
      return null;
    }
    const verVale = {
      texto: 'Ver vale',
      ejecutar: () => void this.router.navigate(['/cortes', this.corteId(), 'vales', fila.transaccionId]),
    };
    return { principal, demas: [...demas, verVale] };
  }

  protected limpiarFiltros(): void {
    this.estado.setValue('', { emitEvent: false });
    void this.verPagina(null, 0);
  }

  protected cambiarTamano(tamano: number): void {
    this.tamano.set(tamano);
    void this.verPagina(this.motivo(), 0);
  }

  protected async verPagina(motivo: string | null, numero: number): Promise<void> {
    this.motivo.set(motivo);
    this.estadoElegido.set(this.estado.value);
    this.seleccion.set(new Set());
    void this.router.navigate([], {
      relativeTo: this.ruta,
      queryParams: {
        ...escribirLista({ motivo, estado: this.estado.value || null, tamano: this.tamano(), pagina: numero }, LISTA_EN_LA_DIRECCION),
        rastro: this.errorDelRastro() ?? this.rastroPorAbrir,
      },
      queryParamsHandling: 'merge',
      replaceUrl: false,
    });
    this.cargandoLaLista.set(true);
    this.errorDeLaLista.set(null);
    try {
      this.pagina.set(
        await firstValueFrom(this.cortes.errores(this.corte(), motivo, numero, this.tamano(), this.estado.value || null)),
      );
    } catch (error) {
      this.errorDeLaLista.set(diagnosticoDe(error));
    } finally {
      this.cargandoLaLista.set(false);
    }
  }

  /** «Volver a intentar» de la lista: la misma página con los mismos filtros, sin recargar el resto. */
  protected reintentarLaLista(): void {
    void this.verPagina(this.motivo(), this.pagina()?.page ?? this.paginaPedida);
  }

  /** «Volver a intentar» de la pantalla, cuando no llegó ni el resumen. */
  protected reintentar(): void {
    this.error.set(null);
    void this.recargar();
  }

  protected elegir(fila: ErrorDeConciliacion, elegido: boolean): void {
    const nueva = new Set(this.seleccion());
    if (elegido) {
      nueva.add(fila.id);
    } else {
      nueva.delete(fila.id);
    }
    this.seleccion.set(nueva);
  }

  protected elegirTodos(elegidos: boolean): void {
    this.seleccion.set(elegidos ? new Set(this.tratables().map((fila) => fila.id)) : new Set());
  }

  /** Descartar con el diálogo común con justificación y los textos de siempre (UXC-10; DLG-03, VF-27). */
  protected async descartar(): Promise<void> {
    const ids = [...this.seleccion()];
    let resultado: ResultadoDeAcciones | null = null;
    const justificacion = await justificar(this.dialogo, {
      titulo: `Descartar ${ids.length} ${ids.length === 1 ? 'error' : 'errores'}`,
      consecuencia:
        'Descarte solo lo que no es un error. El vale sigue fuera de lo conciliado y no va al archivo del ERP; el error ' +
        'deja de impedir el cierre del corte. Queda quién lo descartó, cuándo y por qué.',
      accion: 'Descartar',
      destructiva: true,
      etiqueta: 'Justificación',
      guardar: async (texto) => {
        try {
          resultado = await firstValueFrom(this.erroresApi.aplicar(ids, 'DESCARTAR', texto, null));
        } catch (error) {
          throw diagnosticoDe(error);
        }
      },
    });
    if (justificacion !== null && resultado !== null) {
      await this.despuesDeAplicar(ids, 'DESCARTAR', resultado);
    }
  }

  /** Solo si todos los elegidos pasan la verificación del sobrante (VF-28): el backend la ofrece en cada error. */
  protected readonly derivables = computed(() => {
    const elegidos = (this.pagina()?.content ?? []).filter((fila) => this.seleccion().has(fila.id));
    return elegidos.length > 0 && elegidos.every((fila) => fila.accionesDisponibles.includes('DERIVAR_SOBRANTE'));
  });

  /** DLG-08: el vale se declara sobrante y se registra con su texto contable (RB-23; AP-225). */
  protected async derivarASobrante(): Promise<void> {
    const ids = [...this.seleccion()];
    let resultado: ResultadoDeAcciones | null = null;
    const hecho = await confirmar(this.dialogo, {
      titulo: 'Derivar a sobrante',
      consecuencia:
        `${ids.length === 1 ? 'El vale elegido se declara sobrante' : `Los ${ids.length} vales elegidos se declaran sobrantes`}: ` +
        'no tienen cruce ni cuenta por cobrar en ningún liquidador. Se registran con su texto contable para la plantilla de otras ' +
        'cuentas por pagar, y se pueden devolver a errores mientras no se exporten.',
      accion: 'Derivar',
      enCurso: 'Derivando…',
      guardar: async () => {
        resultado = await conDiagnostico(this.erroresApi.aplicar(ids, 'DERIVAR_SOBRANTE'));
      },
    });
    if (hecho && resultado !== null) {
      this.trabajando.set(true);
      this.errorDeFila.set(null);
      await this.despuesDeAplicar(ids, 'DERIVAR_SOBRANTE', resultado);
      this.trabajando.set(false);
    }
  }

  /** En lote, el error queda asignado a quien lo toma. */
  protected async tomarParaInvestigar(): Promise<void> {
    await this.aplicar([...this.seleccion()], 'MARCAR_INVESTIGACION');
  }

  /** Desde la fila (OPA-028): el error queda asignado a quien lo toma. */
  protected async tomar(fila: ErrorDeConciliacion): Promise<void> {
    const usuario = this.sesion.usuario();
    if (!usuario) {
      return;
    }
    const indice = this.indiceDe(fila.id);
    this.trabajando.set(true);
    this.errorDeFila.set(null);
    try {
      await firstValueFrom(this.erroresApi.asignar(fila.id, usuario.id));
      this.lote.set({ accion: RESULTADO_DE_LA_ACCION.MARCAR_INVESTIGACION, hechas: 1, elegidas: 1, noHechas: [] });
      this.error.set(null);
      await this.recargar();
      this.enfocarDespues(fila.id, indice);
    } catch (error) {
      this.errorDeFila.set({ errorId: fila.id, diagnostico: diagnosticoDe(error) });
    } finally {
      this.trabajando.set(false);
    }
  }

  protected async reprocesar(): Promise<void> {
    const cuantos = this.resumen()?.pendientes ?? 0;
    this.falloDelReproceso.set(null);
    await confirmar(this.dialogo, {
      titulo: 'Reprocesar los pendientes',
      consecuencia:
        `Se volverán a cruzar los ${cuantos} errores pendientes, salvo los rechazos del liquidador, con el último reporte de ` +
        'cuentas por cobrar cargado. Lo ya conciliado no cambia y la ecuación de control se vuelve a calcular.',
      nota: 'Si caja registró algo después del último reporte, cárguelo antes en la ingesta.',
      accion: 'Reprocesar',
      enCurso: 'Lanzando el reproceso…',
      guardar: async () => {
        const lanzado = await conDiagnostico(this.cortes.reprocesar(this.corte()));
        this.trabajando.set(true);
        this.seguimiento.set({ datos: this.progresoService.seguir(lanzado.corridaId), cuantos });
      },
    });
  }

  /** Una acción sobre los errores elegidos: el resultado dice cuáles no se hicieron y por qué (UXC-29). */
  private async aplicar(ids: number[], accion: AccionDeError): Promise<void> {
    this.trabajando.set(true);
    this.errorDeFila.set(null);
    try {
      await this.despuesDeAplicar(ids, accion, await firstValueFrom(this.erroresApi.aplicar(ids, accion)));
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.trabajando.set(false);
    }
  }

  private async despuesDeAplicar(ids: number[], accion: AccionDeError, resultado: ResultadoDeAcciones): Promise<void> {
    const filas = this.pagina()?.content ?? [];
    const nombre = (errorId: number): string => {
      const fila = filas.find((candidata) => candidata.id === errorId);
      return fila?.voucher ? `Vale ${fila.voucher}` : `Error ${errorId}`;
    };
    this.lote.set({
      accion: RESULTADO_DE_LA_ACCION[accion] ?? 'Errores tratados:',
      hechas: resultado.aplicados.length,
      elegidas: ids.length,
      noHechas: resultado.rechazados.map((rechazado) => ({
        objeto: nombre(rechazado.errorId),
        motivo: importesLegibles(`${rechazado.quePaso}. ${rechazado.porQue}.`),
      })),
    });
    this.error.set(null);
    await this.recargar();
    void this.corteActual?.recargar().catch(() => undefined);
  }

  private indiceDe(errorId: number): number {
    return (this.pagina()?.content ?? []).findIndex((fila) => fila.id === errorId);
  }

  /**
   * Tras tratar un error, el foco no vuelve al principio (UXA-03; UXK-12): se queda en su fila si sigue en la lista, o
   * pasa a la que ocupa ahora su lugar; si no queda ninguna, al título de la lista.
   */
  private enfocarDespues(errorId: number, indice: number): void {
    afterNextRender(
      () => {
        const raiz = this.elemento.nativeElement;
        const filas = Array.from(raiz.querySelectorAll<HTMLElement>('tbody tr[data-error]'));
        const misma = filas.find((fila) => fila.dataset['error'] === String(errorId));
        const destino = misma ?? filas[Math.min(Math.max(indice, 0), filas.length - 1)];
        const enfocable = destino?.querySelector<HTMLElement>('td.acciones button, td button');
        if (enfocable) {
          enfocable.focus();
        } else {
          raiz.querySelector<HTMLElement>('#titulo-lista, #titulo-motivos')?.focus();
        }
      },
      { injector: this.inyector },
    );
  }

  private async recargar(): Promise<void> {
    try {
      this.resumen.set(await firstValueFrom(this.cortes.resumenDeErrores(this.corte())));
      const numero = this.pagina()?.page ?? this.paginaPedida;
      await this.verPagina(this.motivo(), numero);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }
}
