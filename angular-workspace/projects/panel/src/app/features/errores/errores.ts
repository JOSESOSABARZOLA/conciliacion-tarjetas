import { Cargando } from '../../shared/cargando/cargando';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { estadoLegible } from '../../shared/estado/catalogo-de-estados';
import { lineaDeFiltros } from '../../shared/estado-vacio/estado-vacio';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Component, computed, DestroyRef, inject, input, OnInit, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import {
  AccionDeError,
  ErrorDeConciliacion,
  ImporteAlErp,
  Pagina,
  Progreso,
  RastroDeError,
  ResultadoDeAcciones,
  ResumenDeErrores,
} from '../../core/api/contrato';
import { CorridasApi } from '../../core/api/corridas-api';
import { CortesApi } from '../../core/api/cortes-api';
import { ErroresApi } from '../../core/api/errores-api';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { ConfirmarDerivacion } from './confirmar-derivacion';
import { ConfirmarReproceso } from './confirmar-reproceso';
import { AceptarDiferencia, DiferenciaAceptada } from './aceptar-diferencia';
import { ConciliarVariasLineas } from './conciliar-varias-lineas';
import { DescartarErrores } from './descartar-errores';
import { RastroDelError } from './rastro-del-error';
import { OpcionDeFiltro } from '../../shared/chips-de-filtro/chips-de-filtro';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { Icono } from '../../shared/icono/icono';
import { PanelLateral } from '../../shared/panel-lateral/panel-lateral';
import { contextoDelCorte, CortesConocidos, tituloConLiquidador } from '../../core/marco/cortes-conocidos';
import { Paginacion } from '../../shared/paginacion/paginacion';
import { enColaEnPalabras } from '../../shared/formato/cola';
import { ANCHO_DE_DIALOGO } from '../../shared/medidas/medidas';

const TAMANO_DE_PAGINA = 50;
/** Cada cuánto se pregunta el avance del reproceso: 2 s, y 10 s con la pestaña oculta (DOC-015 §5.6.2). */
const SONDEO_MS = 2000;
const SONDEO_OCULTA_MS = 10000;

/** Los estados del error en el orden del filtro; el nombre sale del catálogo único (CUI-22). */
const ESTADOS_DEL_ERROR = ['ABIERTO', 'EN_INVESTIGACION', 'EN_REPROCESO', 'RESUELTO_MATCH', 'RESUELTO_SOBRANTE', 'DESCARTADO'];

/**
 * Las acciones del diseño que aún no se pueden aplicar, y por qué (AP-223). «Corregir el voucher» no está: los datos
 * recibidos no se corrigen aquí, sino en AX (AP-262, AP-273).
 */
const NO_DISPONIBLES = [
  { accion: 'Reclasificar a otro banco', porQue: 'falta definir qué asiento contable implica' },
];

/**
 * SCR-008: los errores de un corte agrupados por motivo, con su diagnóstico y su acción sugerida; descartar con
 * justificación, tomar para investigar y reprocesar solo lo pendiente (HU-036 a HU-038; AP-223).
 */
@Component({
  selector: 'conc-errores',
  imports: [
    Paginacion,
    Encabezado,
    Icono,
    PanelLateral,
    RastroDelError,
    TarjetaDeDiagnostico,
    Cargando,
    EstadoVacio,
    EtiquetaDeEstado,
    ImportePipe,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatSelectModule,
    ReactiveFormsModule,
    MatProgressBarModule,
  ],
  templateUrl: './errores.html',
  styleUrl: './errores.scss',
})
export class Errores implements OnInit {
  private readonly cortes = inject(CortesApi);
  private readonly erroresApi = inject(ErroresApi);
  private readonly corridas = inject(CorridasApi);
  private readonly sesion = inject(Sesion);
  private readonly dialogo = inject(MatDialog);
  private sondeo: ReturnType<typeof setTimeout> | null = null;

  /** El corte de la ruta {@code errores/:corteId}. */
  readonly corteId = input.required<string>();
  /** El error cuyo rastro se abre al entrar, desde «Ir al error» del detalle de un voucher (SCR-007; AP-302). */
  readonly rastro = input<string>();

  protected readonly corte = computed(() => Number(this.corteId()));
  private readonly cortesConocidos = inject(CortesConocidos);
  /** El título y el contexto con el liquidador y las fechas del corte, como el prototipo (iteración 2, 1.6). */
  protected readonly titulo = computed(() =>
    tituloConLiquidador('Errores', this.cortesConocidos.delCorte(this.corte())),
  );
  protected readonly contexto = computed(() =>
    contextoDelCorte(this.cortesConocidos.delCorte(this.corte()), 'lo que el motor no pudo conciliar, por motivo, con qué hacer en cada caso'),
  );
  protected readonly resumen = signal<ResumenDeErrores | null>(null);
  protected readonly motivo = signal<string | null>(null);
  /** El nombre del motivo filtrado, como lo dice el catálogo, y no su código (AP-271). */
  protected readonly nombreDelMotivo = computed(() => {
    const codigo = this.motivo();
    return this.resumen()?.porMotivo.find((grupo) => grupo.motivo === codigo)?.etiqueta ?? codigo;
  });
  /** El estado elegido; vacío es «Todos los estados», que la lista muestra (con `null`, `mat-select` quedaría en blanco). */
  protected readonly estado = new FormControl('', { nonNullable: true });
  /** Los estados como chips, sin conteo: el backend no lo da por estado (C6). */
  protected readonly opcionesDeEstado: OpcionDeFiltro[] = [
    { valor: '', texto: 'Todos los estados' },
    ...ESTADOS_DEL_ERROR.map((valor) => ({ valor, texto: estadoLegible('error', valor).etiqueta })),
  ];
  /** El rastro que se está mirando en el panel lateral, y de qué error es. */
  protected readonly rastroAbierto = signal<RastroDeError | null>(null);
  protected readonly errorDelRastro = signal<number | null>(null);
  protected readonly pagina = signal<Pagina<ErrorDeConciliacion> | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly puedeOperar = signal(false);
  protected readonly seleccion = signal<ReadonlySet<number>>(new Set());
  protected readonly resultado = signal<ResultadoDeAcciones | null>(null);
  protected readonly trabajando = signal(false);
  protected readonly reproceso = signal<Progreso | null>(null);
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
    inject(DestroyRef).onDestroy(() => this.detenerSondeo());
  }

  async ngOnInit(): Promise<void> {
    this.puedeOperar.set(this.sesion.tieneRol(OPERAN));
    await this.recargar();
    const rastro = Number(this.rastro());
    if (Number.isInteger(rastro) && rastro > 0) {
      await this.abrirRastro(rastro);
    }
  }


  /** El rastro del error, en el panel lateral junto a la lista (OPA-081; AP-276; rediseño, plan §7). */
  protected async verRastro(fila: ErrorDeConciliacion): Promise<void> {
    await this.abrirRastro(fila.id);
  }

  private async abrirRastro(errorId: number): Promise<void> {
    try {
      const rastro = await firstValueFrom(this.erroresApi.rastro(errorId));
      this.errorDelRastro.set(errorId);
      this.rastroAbierto.set(rastro);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  protected cerrarRastro(): void {
    this.rastroAbierto.set(null);
    this.errorDelRastro.set(null);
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

  protected limpiarFiltros(): void {
    this.estado.setValue('', { emitEvent: false });
    void this.verPagina(null, 0);
  }

  protected async verPagina(motivo: string | null, numero: number): Promise<void> {
    this.motivo.set(motivo);
    this.seleccion.set(new Set());
    try {
      this.pagina.set(
        await firstValueFrom(this.cortes.errores(this.corte(), motivo, numero, TAMANO_DE_PAGINA, this.estado.value || null)),
      );
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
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

  protected async descartar(): Promise<void> {
    const ids = [...this.seleccion()];
    const justificacion = await firstValueFrom(
      this.dialogo
        .open<DescartarErrores, number, string>(DescartarErrores, { data: ids.length, width: ANCHO_DE_DIALOGO.mediano })
        .afterClosed(),
    );
    if (justificacion) {
      await this.aplicar(ids, 'DESCARTAR', justificacion);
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
    const confirmado = await firstValueFrom(
      this.dialogo
        .open<ConfirmarDerivacion, number, boolean>(ConfirmarDerivacion, { data: ids.length, width: ANCHO_DE_DIALOGO.mediano })
        .afterClosed(),
    );
    if (confirmado) {
      await this.aplicar(ids, 'DERIVAR_SOBRANTE');
    }
  }

  /**
   * Una partida en varias líneas, desde su fila: la analista revisó el rastro y decide que es el mismo cobro (AP-364).
   * Uno a uno y con su justificación.
   */
  protected async conciliarVariasLineas(fila: ErrorDeConciliacion): Promise<void> {
    const justificacion = await firstValueFrom(
      this.dialogo
        .open<ConciliarVariasLineas, ErrorDeConciliacion, string>(ConciliarVariasLineas, { data: fila, width: ANCHO_DE_DIALOGO.mediano })
        .afterClosed(),
    );
    if (justificacion) {
      await this.aplicar([fila.id], 'CONCILIAR_VARIAS_LINEAS', justificacion);
    }
  }

  /**
   * Una diferencia de valor, desde su fila: la analista elige qué importe va al ERP y lo justifica (AP-367). Uno a uno.
   */
  protected async aceptarDiferencia(fila: ErrorDeConciliacion): Promise<void> {
    const decision = await firstValueFrom(
      this.dialogo
        .open<AceptarDiferencia, ErrorDeConciliacion, DiferenciaAceptada>(AceptarDiferencia, {
          data: fila,
          width: ANCHO_DE_DIALOGO.mediano,
        })
        .afterClosed(),
    );
    if (decision) {
      await this.aplicar([fila.id], 'ACEPTAR_AJUSTE', decision.justificacion, decision.importeAlErp);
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
    this.trabajando.set(true);
    try {
      await firstValueFrom(this.erroresApi.asignar(fila.id, usuario.id));
      this.resultado.set({ aplicados: [{ errorId: fila.id, estado: 'EN_INVESTIGACION' }], rechazados: [] });
      this.error.set(null);
      await this.recargar();
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.trabajando.set(false);
    }
  }

  protected async reprocesar(): Promise<void> {
    const confirmado = await firstValueFrom(
      this.dialogo
        .open<ConfirmarReproceso, number, boolean>(ConfirmarReproceso, {
          data: this.resumen()?.pendientes ?? 0,
          width: ANCHO_DE_DIALOGO.mediano,
        })
        .afterClosed(),
    );
    if (!confirmado) {
      return;
    }
    this.trabajando.set(true);
    try {
      const lanzado = await firstValueFrom(this.cortes.reprocesar(this.corte()));
      await this.seguirReproceso(lanzado.corridaId);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
      this.trabajando.set(false);
    }
  }

  private async aplicar(
    ids: number[],
    accion: AccionDeError,
    justificacion: string | null = null,
    importeAlErp: ImporteAlErp | null = null,
  ): Promise<void> {
    this.trabajando.set(true);
    try {
      this.resultado.set(await firstValueFrom(this.erroresApi.aplicar(ids, accion, justificacion, importeAlErp)));
      this.error.set(null);
      await this.recargar();
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.trabajando.set(false);
    }
  }

  private async seguirReproceso(corridaId: number): Promise<void> {
    try {
      const avance = await firstValueFrom(this.corridas.progreso(corridaId));
      if (avance.estado !== 'EN_EJECUCION') {
        this.reproceso.set(avance.estado === 'FALLIDA' ? avance : null);
        this.trabajando.set(false);
        await this.recargar();
        return;
      }
      this.reproceso.set(avance);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
    const espera = document.visibilityState === 'hidden' ? SONDEO_OCULTA_MS : SONDEO_MS;
    this.sondeo = setTimeout(() => void this.seguirReproceso(corridaId), espera);
  }

  private detenerSondeo(): void {
    if (this.sondeo !== null) {
      clearTimeout(this.sondeo);
      this.sondeo = null;
    }
  }

  private async recargar(): Promise<void> {
    try {
      this.resumen.set(await firstValueFrom(this.cortes.resumenDeErrores(this.corte())));
      await this.verPagina(this.motivo(), this.pagina()?.page ?? 0);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }
}
