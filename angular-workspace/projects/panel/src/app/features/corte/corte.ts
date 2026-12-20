import { Cargando } from '../../shared/cargando/cargando';
import { Icono } from '../../shared/icono/icono';
import { Alerta } from '../../shared/alerta/alerta';
import { ArchivosRechazados } from '../../shared/archivos-rechazados/archivos-rechazados';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import {
  afterNextRender,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  Injector,
  input,
  OnInit,
  signal,
  untracked,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { NgTemplateOutlet } from '@angular/common';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { BancosApi } from '../../core/api/bancos-api';
import { Banco, Corrida, CorridaResumen, CorteDetalle, EtapaDeCorrida, Progreso } from '../../core/api/contrato';
import { CortesApi } from '../../core/api/cortes-api';
import { CorridasApi } from '../../core/api/corridas-api';
import { ExportablesApi } from '../../core/api/exportables-api';
import { DescargaArchivoService } from '../../core/descargas/descarga-archivo';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { Encabezado } from '../../shared/encabezado/encabezado';
import {
  AVISO_SIN_FECHAS_DE_LOS_VALES,
  fechasDeLosVales,
  formatearImporte,
  formatearPorcentaje,
  nombreDelCorte,
} from '../../shared/formato/formatos';
import { enColaEnPalabras } from '../../shared/formato/cola';
import { Paso, Pasos } from '../../shared/pasos/pasos';
import { EnlaceDeTarjeta, PideAccion, TarjetaDeCifra } from '../../shared/tarjeta-de-cifra/tarjeta-de-cifra';
import { BalanceDeLaCorrida } from './balance-de-la-corrida';
import { ETAPAS_DEL_CORTE, estadosDeLasEtapas, NOMBRE_DEL_TIPO, pasoActual, pendienteDelBanco } from './etapas-del-corte';
import { ProgresoService, Seguimiento } from '../../core/progreso/progreso';
import { CorteActual } from './corte-actual';
import { ImportesLegiblesPipe } from '../../shared/formato/importes-legibles-pipe';

/** Cada cuánto se pregunta el avance: 2 s, y 10 s con la pestaña oculta (DOC-015 §5.6.2). */

/**
 * Un paso de la lista para cerrar el corte, leído de `checklistCierre`, con la pantalla donde se resuelve y el nombre
 * de la acción que lleva a ella. Los pendientes van primero (plan de la iteración 2, 1.13).
 */
interface PasoDelCierre {
  texto: string;
  listo: boolean;
  detalle: string;
  ruta: readonly (string | number)[] | null;
  parametros?: Record<string, number>;
  /** El botón principal de la etapa 4 cuando es el primer pendiente con pantalla (F3, AP-454). */
  accion: string | null;
  /**
   * Cuándo se sabe, si aún no se puede saber: un cero antes de conciliar no es un logro, así que no lleva visto ni cuenta
   * como pendiente (F2 de la crítica del UX-07, AP-454).
   */
  seSabe: string | null;
  /** Qué significa la condición, si el nombre no basta (F16). */
  ayuda: string | null;
}

/** Primero lo pendiente, luego lo que aún no se sabe y al final lo listo. */
function orden(paso: PasoDelCierre): number {
  return paso.seSabe ? 1 : paso.listo ? 2 : 0;
}

/** Una tarjeta de cifra del corte: las cifras son las de la última corrida completada, formateadas, sin cuentas. */
interface CifraDelCorte {
  etiqueta: string;
  cifra: string;
  detalle: string | null;
  enlace: EnlaceDeTarjeta | null;
  pideAccion: PideAccion;
  motivo: string | null;
  /** Nada pendiente: lleva el icono de éxito. */
  resuelta: boolean;
}

/**
 * SCR-006: un corte con sus tres etapas (preparar, banco, conciliar con el ERP; AP-293) y el cierre, lo que falta para
 * cerrarlo, su historial de corridas, el avance de la que está en curso y el detalle vale a vale (HU-024, HU-026). Una
 * sola acción principal, la del paso actual, en el panel bajo la franja de etapas (AP-325): el encabezado solo navega.
 */
@Component({
  selector: 'conc-corte',
  imports: [
    ImportesLegiblesPipe,
    Alerta,
    ArchivosRechazados,
    BalanceDeLaCorrida,
    Encabezado,
    Icono,
    Pasos,
    TarjetaDeCifra,
    TarjetaDeDiagnostico,
    Cargando,
    EstadoVacio,
    EtiquetaDeEstado,
    FechaHoraPipe,
    NgTemplateOutlet,
    RouterLink,
    MatButtonModule,
    MatProgressBarModule,
  ],
  templateUrl: './corte.html',
  styleUrl: './corte.scss',
})
export class Corte implements OnInit {
  readonly corteId = input.required<string>();

  private readonly cortes = inject(CortesApi);
  private readonly corridas = inject(CorridasApi);
  private readonly exportables = inject(ExportablesApi);
  private readonly bancosApi = inject(BancosApi);
  private readonly sesion = inject(Sesion);
  private readonly progresoService = inject(ProgresoService);
  /** El corte compartido con las demás pestañas; fuera del espacio del corte (pruebas), se pide aquí. */
  private readonly corteActual = inject(CorteActual, { optional: true });
  /** La corrida en curso que se sigue, con el servicio de avance (AP-057 §6.3; UXT-08). */
  private readonly seguimiento = signal<Seguimiento | null>(null);

  protected readonly corte = signal<CorteDetalle | null>(null);
  protected readonly bancos = signal<Banco[]>([]);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly lanzando = signal(false);
  protected readonly puedeOperar = signal(false);
  protected readonly enEjecucion = computed(() =>
    (this.corte()?.corridas ?? []).some((corrida) => corrida.estado === 'EN_EJECUCION'),
  );
  /** Los nombres de la más reciente, para el aviso de avance o de fallo. */
  protected readonly nombreDeLaUltima = computed(() => NOMBRE_DEL_TIPO[this.corte()?.corridas[0]?.tipo ?? 'CONCILIACION']);
  /** El avance de la corrida en curso, o el de la última si falló. */
  protected readonly progreso = signal<Progreso | null>(null);
  /** El avance de la corrida en curso: ocupa el lugar del botón del paso actual (AP-325). */
  protected readonly avanceEnCurso = computed(() => {
    const avance = this.progreso();
    return avance?.estado === 'EN_EJECUCION' ? avance : null;
  });
  /** Si espera su turno, en lugar de la barra (SCR-006; AP-391). */
  protected readonly textoDeLaCola = (avance: Progreso): string =>
    `${enColaEnPalabras(avance.posicionEnCola, avance.corriendo)}; la suya empieza en cuanto termine una.`;
  protected readonly avanceFallido = computed(() => {
    const avance = this.progreso();
    return avance?.estado === 'FALLIDA' ? avance : null;
  });
  protected readonly sinConexion = signal(false);
  private readonly anfitrion = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly inyector = inject(Injector);
  /** El error de lanzar una etapa, junto a su acción y no sobre el título (F17 de la crítica del UX-07, AP-454). */
  protected readonly errorDelPaso = signal<{ etapa: EtapaDeCorrida; diagnostico: Diagnostico } | null>(null);
  /** Lo que se anunció al terminar la corrida que se seguía: «Conciliación terminada» o su fallo. */
  private readonly alTerminar = signal('');
  /**
   * Lo que oye el lector de pantalla del avance: el paso en curso, la cola y el final, y no cada número que cambia cada
   * 2 s. Un texto igual no se vuelve a anunciar (F23 de la crítica del UX-07, AP-454).
   */
  protected readonly anuncio = computed(() => {
    const avance = this.avanceEnCurso();
    if (avance) {
      return avance.enCola
        ? `${this.nombreDeLaUltima().enCurso}: espera su turno.`
        : `${this.nombreDeLaUltima().enCurso}: ${avance.pasoEtiqueta}.`;
    }
    return this.alTerminar();
  });
  /**
   * La etapa que se vuelve a lanzar desde el aviso de fallo: la de la corrida que falló, si es la del paso actual. Un
   * reproceso no se lanza desde aquí (F18).
   */
  protected readonly reintentoDelFallo = computed<EtapaDeCorrida | null>(() => {
    const tipo = this.corte()?.corridas[0]?.tipo;
    const accion = this.pasoActual()?.accion;
    if (!this.avanceFallido()) {
      return null;
    }
    if (tipo === 'PREPARACION' && accion === 'PREPARAR') {
      return 'PREPARAR';
    }
    return tipo === 'CONCILIACION' && accion === 'CONCILIAR' ? 'CONCILIAR' : null;
  });
  /** Sube cuando termina una corrida, para que el detalle voucher a voucher se vuelva a pedir. */
  protected readonly version = signal(0);
  protected readonly ultimaCompletada = computed(() =>
    (this.corte()?.corridas ?? []).find((corrida) => corrida.estado === 'COMPLETADA'),
  );
  protected readonly rutaDelResumen = (corridaId: number): string => this.corridas.rutaDelResumen(corridaId);
  /** El reporte para el liquidador del corte (OPA-083; AP-276): solo para quien opera (D-T2). */
  protected readonly rutaDelReporteParaElBanco = (corteId: number): string =>
    this.exportables.rutaDelReporteParaElBanco(corteId);
  /**
   * Los archivos con lo que no se concilió (OPA-088, OPA-089; AP-401): solo para quien opera, cuando la última corrida
   * del corte es una conciliación terminada bien.
   */
  protected readonly hayArchivosDeRechazados = computed(
    () =>
      this.puedeOperar() &&
      this.corte()?.etapas.conciliada === true &&
      this.corte()?.corridas[0]?.estado === 'COMPLETADA' &&
      !this.enEjecucion(),
  );
  /** Antes hay que decidir los cruces propuestos: lo que se rechace va en esos archivos. */
  protected readonly crucesPorDecidir = computed(() => this.corte()?.checklistCierre.debilesPendientes ?? 0);
  /** «Salidas del corte»: el resumen de la última corrida, el reporte para el banco y los rechazados (F20, AP-454). */
  protected readonly haySalidas = computed(
    () => this.ultimaCompletada() !== undefined || this.puedeOperar() || this.hayArchivosDeRechazados(),
  );
  protected readonly rutaDeLosRechazadosDelBanco = (corteId: number): string =>
    this.exportables.rutaDeLosRechazadosDelBanco(corteId);
  protected readonly rutaDeLosPendientesDeAx = (corteId: number): string =>
    this.exportables.rutaDeLosPendientesDeAx(corteId);
  private readonly descargasApi = inject(DescargaArchivoService);
  /** La descarga que se está preparando y el error de la última, explicado en tres partes (UXQ-06; UXA-21; UXV-18). */
  protected readonly preparando = signal<string | null>(null);
  protected readonly errorDeDescarga = signal<{ clave: string; diagnostico: Diagnostico } | null>(null);
  /** La última corrida completada con sus términos en importe, para el balance (AP-240). */
  protected readonly balance = signal<Corrida | null>(null);
  protected readonly pasosDelCierre = computed<PasoDelCierre[]>(() => {
    const lista = this.corte()?.checklistCierre;
    if (!lista) {
      return [];
    }
    const corteId = this.corte()?.corteId ?? 0;
    const { preparada, conciliada } = this.corte()?.etapas ?? { preparada: false, conciliada: false };
    const alConciliar = (cuantos: number): string | null => (cuantos === 0 && !conciliada ? 'Se sabe al conciliar' : null);
    const transitoria = this.corte()?.transitoria ?? null;
    const {
      erroresAbiertos,
      montoErroresAbiertos,
      debilesPendientes,
      sobrantesSinExportar,
      exportacionesContabilizadas,
      transitoriaCero,
      valesEsperandoBanco,
    } = lista;
    return [
      {
        texto: 'Errores abiertos',
        listo: erroresAbiertos === 0,
        // Con su importe del backend, si llega: la lista es el único lugar del resumen que dice los errores (F1, AP-454)
        detalle:
          erroresAbiertos === 0
            ? 'Ninguno'
            : montoErroresAbiertos
              ? `${erroresAbiertos} por resolver · ${formatearImporte(montoErroresAbiertos)}`
              : `${erroresAbiertos} por resolver`,
        ruta: ['/errores', corteId],
        accion: 'Resolver los errores abiertos',
        seSabe: alConciliar(erroresAbiertos),
        ayuda: null,
      },
      {
        texto: 'Cruces débiles por confirmar',
        listo: debilesPendientes === 0,
        detalle: debilesPendientes === 0 ? 'Ninguno' : `${debilesPendientes} por confirmar`,
        ruta: ['/cortes', corteId, 'cruces'],
        accion: 'Confirmar los cruces débiles',
        seSabe: alConciliar(debilesPendientes),
        // Qué es un cruce débil, en contexto (F24; glosario de DEC-001)
        ayuda: 'Coinciden solo por algunas llaves: una persona debe confirmarlos.',
      },
      {
        texto: 'Sobrantes sin exportar',
        listo: sobrantesSinExportar === 0,
        detalle: sobrantesSinExportar === 0 ? 'Ninguno' : `${sobrantesSinExportar} por exportar`,
        ruta: ['/sobrantes'],
        parametros: { corteId },
        accion: 'Exportar los sobrantes',
        seSabe: alConciliar(sobrantesSinExportar),
        ayuda: null,
      },
      {
        // D-P4: el corte no se cierra con vales esperando al banco (provisional, Q-113)
        texto: 'Vales esperando al banco',
        listo: valesEsperandoBanco === 0,
        detalle: valesEsperandoBanco === 0 ? 'Ninguno' : `${valesEsperandoBanco} esperan su pago`,
        ruta: ['/cortes', corteId, 'estado-cuenta'],
        accion: 'Ir al estado de cuenta',
        seSabe: valesEsperandoBanco === 0 && !preparada ? 'Se sabe al preparar' : null,
        ayuda: null,
      },
      {
        texto: 'Exportaciones contabilizadas',
        listo: exportacionesContabilizadas,
        detalle: exportacionesContabilizadas ? 'Sí' : 'Aún no',
        // Se contabilizan al registrar el documento del ERP de cada archivo entregado, en su pestaña (EST-07); antes de
        // conciliar aún no hay nada que exportar
        ruta: this.corte()?.etapas.conciliada ? ['/cortes', corteId, 'erp'] : null,
        accion: 'Ir al archivo para el ERP',
        // Antes de conciliar no hay archivo que entregar: aún no es un pendiente (F18)
        seSabe: !exportacionesContabilizadas && !conciliada ? 'Se sabe al conciliar' : null,
        ayuda: 'Los archivos entregados al ERP, con su documento registrado.',
      },
      {
        texto: 'Cuenta transitoria en cero',
        listo: transitoriaCero === true,
        // Con su saldo, si el servidor lo da y no está en cero (F16). Nula mientras el backend no la calcule (D-01): se
        // dice tal cual, sin prometer cuándo (F19). Antes de conciliar no encabeza la lista; después sigue pendiente,
        // porque el cierre la exige (F18)
        detalle:
          transitoriaCero === null
            ? 'Aún no se calcula'
            : transitoriaCero
              ? 'Sí'
              : transitoria
                ? `No · ${formatearImporte(transitoria)}`
                : 'No',
        ruta: null,
        accion: null,
        seSabe: transitoriaCero === null && !conciliada ? 'Aún no se calcula' : null,
        // Qué es, en contexto y sin códigos internos (F2, F24; glosario de DEC-001)
        ayuda:
          'La cuenta puente de la liquidación: recibe los vales liquidados y las partidas del banco, y debe quedar ' +
          'en cero al cerrar el corte.',
      },
    ]
      // Lo que aún no se sabe no está listo, aunque su cuenta sea cero (F2)
      .map((paso) => (paso.seSabe ? { ...paso, listo: false } : paso))
      .sort((uno, otro) => orden(uno) - orden(otro));
  });
  /** Si queda algo por cumplir: la ecuación puede cuadrar con el corte aún sin estar listo para cerrar (F5). */
  protected readonly hayPendientes = computed(() => this.pasosDelCierre().some((paso) => !paso.listo && !paso.seSabe));
  /** Si algo de la lista aún no se sabe: entonces no está «todo listo», aunque no quede nada por hacer. */
  protected readonly hayPorSaber = computed(() => this.pasosDelCierre().some((paso) => paso.seSabe !== null));
  /**
   * La acción principal de la etapa 4: lleva al primer pendiente que se resuelve en una pantalla, en el orden de la
   * lista. Sin ninguno, no hay botón (F3 de la crítica del UX-07, AP-454).
   */
  protected readonly primerPendiente = computed(
    () => this.pasosDelCierre().find((paso) => !paso.listo && !paso.seSabe && paso.ruta !== null) ?? null,
  );
  /** En la etapa 4 la lista para cerrar es el paso actual; antes y con el corte cerrado, va en la columna lateral. */
  protected readonly cierreEnElPaso = computed(() => this.pasoActual()?.accion === 'LO_QUE_FALTA');
  /**
   * Las tres etapas (AP-293) y el cierre como cuarto paso (AP-325): las listas con su resultado y un enlace para
   * consultarlo, la actual y las bloqueadas con la condición que las habilita. El cierre no dice cuántas condiciones
   * están listas (D6 de AP-310): eso sería contarlas en el navegador.
   */
  protected readonly pasosDelCorte = computed<Paso[]>(() => {
    const corte = this.corte();
    if (!corte) {
      return [];
    }
    const estados = estadosDeLasEtapas(corte);
    return ETAPAS_DEL_CORTE.map((etapa, indice) => {
      const estado = estados[indice];
      if (estado === 'en-curso') {
        return { titulo: etapa.titulo, estado, detalle: 'Paso actual' };
      }
      if (estado === 'bloqueado') {
        return { titulo: etapa.titulo, estado, detalle: etapa.seHabilita };
      }
      return { titulo: etapa.titulo, estado, textoDelEstado: 'Lista', ...this.resultadoDeLaEtapa(corte, indice) };
    });
  });
  /** El paso actual con lo que hace y su acción, o nulo con el corte cerrado (AP-325). */
  protected readonly pasoActual = computed(() => {
    const corte = this.corte();
    return corte ? pasoActual(corte) : null;
  });
  /**
   * Las cifras del corte que no están en otro lugar: los vales con su importe declarado y el cruce, de la última corrida
   * completada; no hay tarjetas sin ella. Los errores abiertos y los cruces débiles por confirmar ya no tienen tarjeta:
   * los dicen la lista para cerrar y los contadores de las pestañas, contados ahora (F1 de la crítica del UX-07, AP-454).
   */
  protected readonly cifras = computed<CifraDelCorte[] | null>(() => {
    const corrida = this.balance();
    if (!this.corte() || !corrida?.resultados || !corrida.montos) {
      return null;
    }
    const { resultados } = corrida;
    return [
      {
        etiqueta: 'Vales del corte',
        cifra: String(resultados.totalRegistros),
        detalle: `${formatearImporte(resultados.totalMonto)} declarados`,
        enlace: null,
        pideAccion: 'no',
        motivo: null,
        resuelta: false,
      },
      {
        etiqueta: 'Cruce con cuentas por cobrar',
        // Una preparación no cruza: el porcentaje llega con la conciliación (Corte-etapa3-v2, AP-325)
        cifra: corrida.tipo === 'PREPARACION' ? '—' : formatearPorcentaje(corrida.pctCruce),
        // Con las cifras de la misma corrida, para que el porcentaje tenga referencia (F15)
        detalle:
          corrida.tipo === 'PREPARACION'
            ? 'Se calcula al conciliar'
            : `${resultados.conciliadas} de ${resultados.totalRegistros} ${resultados.totalRegistros === 1 ? 'vale conciliado' : 'vales conciliados'}`,
        enlace: null,
        pideAccion: 'no',
        motivo: null,
        resuelta: false,
      },
    ];
  });

  constructor() {
    // El avance lo consulta `ProgresoService`; al terminar la corrida, el corte se vuelve a pedir
    effect(() => {
      const seguimiento = this.seguimiento();
      if (!seguimiento) {
        return;
      }
      const avance = seguimiento.avance();
      const final = seguimiento.final();
      this.sinConexion.set(seguimiento.sinConexion());
      untracked(() => {
        if (final) {
          const nombres = this.nombreDeLaUltima();
          this.alTerminar.set(final.estado === 'FALLIDA' ? `${nombres.fallo}.` : `${nombres.terminada}.`);
          this.seguimiento.set(null);
          this.progreso.set(null);
          this.version.update((version) => version + 1);
          void this.cargar().then(() => this.enfocarElPaso(true));
        } else if (avance) {
          this.progreso.set(avance);
        }
      });
    });
  }

  async ngOnInit(): Promise<void> {
    this.puedeOperar.set(this.sesion.tieneRol(OPERAN));
    try {
      this.bancos.set(await firstValueFrom(this.bancosApi.todos()));
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
    await this.cargar();
  }

  /**
   * «Corte del 12 al 26-nov-2026»: las fechas de sus vales en corto, tal como constan en los archivos, y no la semana
   * calculada del corte (AP-442). Sin preparar no hay vales guardados: se dice cuándo se ven (AP-444).
   */
  protected periodo(corte: CorteDetalle): string {
    return fechasDeLosVales(corte) === null
      ? `${nombreDelCorte(corte)} · ${AVISO_SIN_FECHAS_DE_LOS_VALES}`
      : nombreDelCorte(corte);
  }

  protected liquidador(bancoId: number): string {
    return this.bancos().find((banco) => banco.id === bancoId)?.nombre ?? `Liquidador ${bancoId}`;
  }

  protected tipo(corrida: CorridaResumen): string {
    return NOMBRE_DEL_TIPO[corrida.tipo]?.historial ?? corrida.tipo;
  }

  /**
   * Por qué no se puede preparar el corte, o nulo si se puede. Sin archivos validados por preparar, el backend responde
   * 422 con su motivo, que se muestra.
   */
  protected motivoParaPreparar(corte: CorteDetalle): string | null {
    if (this.enEjecucion()) {
      return 'Hay una corrida en curso.';
    }
    return corte.etapas.preparada
      ? 'El corte ya está preparado. Se vuelve a preparar cuando llegue otro archivo validado.'
      : null;
  }

  /** Lo que dice el aviso de los archivos rechazados: no impide preparar ni conciliar (AP-407). */
  protected tituloDeLosRechazados(corte: CorteDetalle): string {
    const cuantos = corte.archivosRechazados.length;
    const faltan = cuantos === 1 ? 'falta 1 archivo que se rechazó' : `faltan ${cuantos} archivos que se rechazaron`;
    return corte.etapas.preparada
      ? `Corte incompleto: ${faltan} y sus vales no están en esta conciliación`
      : `Corte incompleto: ${faltan}. Resuélvalo antes de preparar`;
  }

  /** Por qué no se puede conciliar con las cuentas por cobrar, o nulo si se puede (AP-293). */
  protected motivoParaConciliar(corte: CorteDetalle): string | null {
    const { preparada, bancoListo, liquidacionesPorDecidir } = corte.etapas;
    if (this.enEjecucion()) {
      return 'Hay una corrida en curso.';
    }
    if (!preparada) {
      return 'Primero prepare el corte.';
    }
    if (!bancoListo) {
      return pendienteDelBanco(liquidacionesPorDecidir);
    }
    return null;
  }

  /**
   * Lo que dice una etapa lista y dónde se consulta. Las cifras son las del backend: los vales de la última corrida
   * completada y el porcentaje de cruce de la última conciliación.
   */
  private resultadoDeLaEtapa(corte: CorteDetalle, indice: number): Pick<Paso, 'detalle' | 'enlace'> {
    const completadas = corte.corridas.filter((corrida) => corrida.estado === 'COMPLETADA');
    switch (indice) {
      case 0: {
        const vales = this.balance()?.resultados?.totalRegistros;
        const preparacion = completadas.find((corrida) => corrida.tipo === 'PREPARACION');
        return {
          detalle: vales === undefined ? 'Preparado' : `Preparado · ${vales === 1 ? '1 vale' : `${vales} vales`}`,
          enlace: preparacion
            ? { texto: `Ver la corrida ${preparacion.id}`, ruta: ['/cortes', corte.corteId], fragmento: 'titulo-historial' }
            : null,
        };
      }
      case 1: {
        // Las de varias acreditaciones no frenan la etapa, pero se ven (AP-296)
        const porRevisar = corte.etapas.liquidacionesPorRevisar;
        return {
          // Con alguna por revisar no está «Decidido»: lo que frena la etapa sí, pero falta decidir su pago (F1)
          detalle: porRevisar === 0 ? 'Decidido' : `Lista para conciliar · ${porRevisar} por revisar`,
          enlace: { texto: 'Ver el estado de cuenta', ruta: ['/cortes', corte.corteId, 'estado-cuenta'] },
        };
      }
      case 2: {
        const cruce = completadas.find((corrida) => corrida.tipo === 'CONCILIACION')?.pctCruce ?? null;
        return { detalle: cruce === null ? 'Conciliado' : `Conciliado · ${formatearPorcentaje(cruce)}` };
      }
      default:
        // El cierre solo está listo con el corte cerrado
        return { detalle: 'Cerrado' };
    }
  }

  protected resultado(corrida: CorridaResumen): string {
    if (corrida.cuadra === null) {
      return '—';
    }
    const cruce = corrida.pctCruce === null ? '' : ` · ${formatearPorcentaje(corrida.pctCruce)} de cruce`;
    return (corrida.cuadra ? 'Cuadra' : 'No cuadra') + cruce;
  }

  protected marcas(bancoId: number): string[] {
    return this.bancos().find((banco) => banco.id === bancoId)?.marcas ?? [];
  }

  /** Con la sesión y su nombre; si el servidor falla, se explica junto a la descarga en lugar de guardar el error. */
  protected async descargar(clave: string, url: string, nombre: string): Promise<void> {
    if (this.preparando() !== null) {
      return;
    }
    this.preparando.set(clave);
    this.errorDeDescarga.set(null);
    try {
      await this.descargasApi.descargar(url, nombre);
    } catch (error) {
      this.errorDeDescarga.set({ clave, diagnostico: diagnosticoDe(error) });
    } finally {
      this.preparando.set(null);
    }
  }

  protected async cargar(): Promise<void> {
    try {
      const corte = this.corteActual
        ? await this.corteActual.recargar()
        : await firstValueFrom(this.cortes.detalle(Number(this.corteId())));
      this.corte.set(corte);
      this.error.set(null);
      void this.leerElBalance(corte);
      await this.seguirLaUltima(corte.corridas[0]);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  /** El balance es el de la última corrida completada; sin ninguna, no se muestra. */
  private async leerElBalance(corte: CorteDetalle): Promise<void> {
    const completada = corte.corridas.find((corrida) => corrida.estado === 'COMPLETADA');
    if (!completada) {
      this.balance.set(null);
      return;
    }
    try {
      this.balance.set(await firstValueFrom(this.corridas.corrida(completada.id)));
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  /** La más reciente va primero: si está en curso se sigue su avance; si falló, se dice en qué paso y por qué. */
  private async seguirLaUltima(ultima: CorridaResumen | undefined): Promise<void> {
    this.detenerSondeo();
    if (ultima?.estado === 'EN_EJECUCION') {
      await this.preguntarAvance(ultima.id);
    } else if (ultima?.estado === 'FALLIDA') {
      this.progreso.set(await firstValueFrom(this.corridas.progreso(ultima.id)));
    } else {
      this.progreso.set(null);
    }
  }

  private async preguntarAvance(corridaId: number): Promise<void> {
    this.seguimiento.set(this.progresoService.seguir(corridaId));
  }

  /** Deja de mirar la corrida en esta pantalla; el servicio la sigue hasta que termine (salir y volver la retoma). */
  private detenerSondeo(): void {
    this.seguimiento.set(null);
  }

  protected faltan(segundos: number | null): string {
    if (segundos === null) {
      return 'calculando el tiempo que falta';
    }
    return segundos < 60 ? `faltan unos ${segundos} s` : `faltan unos ${Math.ceil(segundos / 60)} min`;
  }

  protected async lanzar(corte: CorteDetalle, etapa: EtapaDeCorrida): Promise<void> {
    this.lanzando.set(true);
    this.errorDelPaso.set(null);
    this.alTerminar.set('');
    try {
      await firstValueFrom(this.corridas.lanzar(corte.bancoId, corte.corteId, etapa));
      await this.cargar();
      // El botón desaparece al lanzar: el foco va al título del paso, que se queda (F8)
      this.enfocarElPaso(false);
    } catch (error) {
      // El error, junto a la acción que falló y con el foco en él (F17)
      this.errorDelPaso.set({ etapa, diagnostico: diagnosticoDe(error) });
      this.enfocar('#error-del-paso');
    } finally {
      this.lanzando.set(false);
    }
  }

  /**
   * El foco al título del paso actual tras lanzar una etapa o al terminar su corrida. Al terminar, solo si se perdió (el
   * avance que tenía el foco desapareció): no se le quita a quien está en otro sitio.
   */
  private enfocarElPaso(soloSiSePerdio: boolean): void {
    const activo = document.activeElement;
    const perdido = !activo || activo === document.body || !activo.isConnected;
    if (soloSiSePerdio && !perdido) {
      return;
    }
    this.enfocar('.paso-actual .titulo-del-paso');
  }

  private enfocar(selector: string): void {
    afterNextRender(() => this.anfitrion.nativeElement.querySelector<HTMLElement>(selector)?.focus(), {
      injector: this.inyector,
    });
  }
}
