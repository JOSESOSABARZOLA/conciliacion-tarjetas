import { Cargando } from '../../shared/cargando/cargando';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Icono } from '../../shared/icono/icono';
import { Avisos } from '../../core/avisos/avisos';
import { afterNextRender, Component, computed, ElementRef, inject, Injector, input, OnInit, signal, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom, map } from 'rxjs';
import {
  ConfirmacionEnBloque,
  Dinero,
  EstadoDeCuenta as EstadoDeCuentaDeLaApi,
  LiquidacionContraEstadoDeCuenta,
  OrigenFechaPago,
  ResumenEstadoDeCuenta,
  SemaforoContraEstadoDeCuenta,
} from '../../core/api/contrato';
import { EstadoDeCuentaApi } from '../../core/api/estado-de-cuenta-api';
import { conDiagnostico } from '../../core/http/con-diagnostico';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { OpcionDeFiltro, conLasVaciasAlFinal } from '../../shared/chips-de-filtro/chips-de-filtro';
import { ActivatedRoute, Router } from '@angular/router';
import { DescargaArchivoService } from '../../core/descargas/descarga-archivo';
import { BarraDeDescargas, Descarga } from '../../shared/barra-de-descargas/barra-de-descargas';
import { CifraDelControl, Control } from '../../shared/control/control';
import { escribirLista, EsquemaDeLista, leerLista } from '../../shared/estado-de-lista/estado-de-lista';
import { fechasDeLosVales, formatearImporte } from '../../shared/formato/formatos';
import { Importe } from '../../shared/importe/importe';
import { AccionDeFila, AccionesDeFila } from '../../shared/acciones-de-fila/acciones-de-fila';
import { PanelLateral } from '../../shared/panel-lateral/panel-lateral';
import { NavegacionDePanel, vecinosDe } from '../../shared/navegacion-de-panel/navegacion-de-panel';
import { FormularioDelPaso } from '../../shared/paso-de-decision/paso-de-decision';
import { DatosDelPasoConMotivo, PasoConMotivo } from '../../shared/paso-con-motivo/paso-con-motivo';
import { SalidaConfirmable } from '../../core/marco/salida-confirmable';
import { GrupoDeLista, TarjetasDeGrupo } from '../../shared/tarjetas-de-grupo/tarjetas-de-grupo';
import { faltaParaLaPlantilla } from './falta-para-la-plantilla';
import { CorteActual } from '../corte/corte-actual';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { estadoLegible } from '../../shared/estado/catalogo-de-estados';
import { CalculoDeLaLiquidacion } from './calculo-de-la-liquidacion';
import { DetalleDeLaLiquidacion } from './detalle-de-la-liquidacion';
import { ElegirElPago } from './elegir-el-pago';
import { columnasConDatos } from '../../shared/tablas/columnas-con-datos';
import { MetadatosDePagina, Paginacion } from '../../shared/paginacion/paginacion';
import { ConfirmarEnBloque, QueConfirmar } from './confirmar-en-bloque';
import { EtapaBanco } from './etapa-banco';
import { abrirDialogo } from '../../shared/dialogo/abrir-dialogo';
import { Alerta } from '../../shared/alerta/alerta';
import { Ayuda } from '../../shared/ayuda/ayuda';

/** Un color del semáforo, con lo que se ve en el filtro y cuántas liquidaciones tiene en el resumen. */
interface ColorDelSemaforo {
  codigo: SemaforoContraEstadoDeCuenta;
  clave: 'verde' | 'amarillo' | 'rojo' | 'gris';
}

/**
 * SCR-011: las liquidaciones del corte frente al estado de cuenta del banco receptor (HU-041; RIP-03; AP-226).
 * Cruzar propone; una persona confirma o rechaza cada cruce (D-3). Tolerancia cero (AP-277): el semáforo del backend dice
 * qué necesita cada liquidación, y una diferencia, aunque sea de un centavo, solo se acepta con su justificación.
 * Regla provisional hasta Q-113. Arriba, el control del corte que hace la analista: lo acreditado contra el valor a pagar de
 * las liquidaciones, con «cuadra / no cuadra»; la tabla completa suma lo de su tabla dinámica, y el libro de cuadre lo
 * lleva a Excel (AP-286). La liquidación con varias acreditaciones posibles muestra sus créditos, y una persona elige
 * cuál es el pago, uno o varios, o dice que ninguno (AP-296). Todas las cifras son del backend: la pantalla no suma nada.
 */
/**
 * El filtro y la página de las liquidaciones en la dirección (UXD-24; UX-04 UXT-03): `?resultado=` y `?page=`. Así
 * «Atrás» y recargar los devuelven como estaban. Lo que no se reconoce se ignora (DEC-014).
 */
const LISTA_EN_LA_DIRECCION = {
  resultado: { tipo: 'patron', parametro: 'resultado', patron: /^(POR_CONFIRMAR|VERDE|AMARILLO|ROJO|GRIS)$/ },
  pagina: { tipo: 'pagina', parametro: 'page' },
} as const satisfies EsquemaDeLista;

/** Los resultados en que la diferencia es lo que hay que mirar: se destaca, según lo que dice el servidor (UX-03 §1). */
const CON_DIFERENCIA = new Set(['CON_DIFERENCIA', 'COLISION', 'SIN_ACREDITACION']);

/** Cuántos créditos sin liquidación se muestran de una vez (I2-D9). */
const CREDITOS_POR_VEZ = 20;

/** Cuántas liquidaciones se muestran por página (AP-372). */
const LIQUIDACIONES_POR_PAGINA = 20;

/** Una decisión sobre una liquidación, como paso dentro de su panel; `desde`, el texto del botón que la abrió. */
interface PasoDeLaLiquidacion {
  linea: LiquidacionContraEstadoDeCuenta;
  decision: 'ELEGIR' | 'ACEPTAR' | 'RECHAZAR' | 'NINGUNO';
  desde: string;
}

/** El filtro de la tabla: las que esperan confirmación, un color del semáforo o, sin filtro, todas. */
type FiltroDeLiquidaciones = 'POR_CONFIRMAR' | SemaforoContraEstadoDeCuenta | null;

/**
 * La que se puede confirmar en bloque (RB-49), según lo que dice el backend de ella: propuesta, en verde (sin
 * diferencia) y con un solo crédito. Qué cuadra lo decide el backend; aquí solo se lee.
 */
function cuadra(linea: LiquidacionContraEstadoDeCuenta): boolean {
  return (
    linea.resultado === 'PROPUESTA' &&
    linea.semaforo === 'VERDE' &&
    linea.acreditacion !== null &&
    linea.creditos === null &&
    linea.cruceBancarioId !== null
  );
}

/** Los resultados de las liquidaciones, en el orden del resumen, con su conteo del servidor. */
const RESULTADOS: readonly { nombre: string; conteo: (resumen: ResumenEstadoDeCuenta) => number }[] = [
  { nombre: 'Por confirmar', conteo: (resumen) => resumen.propuestas },
  { nombre: 'Conciliadas con el banco', conteo: (resumen) => resumen.confirmadas },
  { nombre: 'Conciliadas con diferencia', conteo: (resumen) => resumen.confirmadasConDiferencia },
  { nombre: 'Por cruzar', conteo: (resumen) => resumen.porCruzar },
  { nombre: 'Con otro monto', conteo: (resumen) => resumen.conDiferencia },
  { nombre: 'Varias acreditaciones', conteo: (resumen) => resumen.colisiones },
  { nombre: 'Sin acreditación', conteo: (resumen) => resumen.sinAcreditacion },
  { nombre: 'Pendientes legítimos', conteo: (resumen) => resumen.pendientesLegitimos },
  { nombre: 'Rechazadas', conteo: (resumen) => resumen.rechazadas },
];

/** En minúsculas y sin tildes: «Única» encuentra «UNICA», como vienen los conceptos del banco. */
function sinTildes(texto: string): string {
  return texto.normalize('NFD').replace(/\p{Diacritic}/gu, '').toLowerCase();
}

/** «a, b y c». */
function enumerar(partes: readonly string[]): string {
  return partes.length === 1 ? partes[0] : `${partes.slice(0, -1).join(', ')} y ${partes[partes.length - 1]}`;
}

@Component({
  selector: 'conc-estado-cuenta',
  imports: [
    Ayuda,
    Alerta,
    AccionesDeFila,
    CalculoDeLaLiquidacion,
    DetalleDeLaLiquidacion,
    Importe,
    PanelLateral,
    NavegacionDePanel,
    ElegirElPago,
    PasoConMotivo,
    BarraDeDescargas,
    Control,
    TarjetasDeGrupo,
    Encabezado,
    EtapaBanco,
    TarjetaDeDiagnostico,
    Cargando,
    EstadoVacio,
    EtiquetaDeEstado,
    FechaPipe,
    Icono,
    ImportePipe,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    Paginacion,
    MatInputModule,
    ReactiveFormsModule,
  ],
  templateUrl: './estado-cuenta.html',
  styleUrl: './estado-cuenta.scss',
})
export class EstadoCuenta implements OnInit, SalidaConfirmable {
  private readonly api = inject(EstadoDeCuentaApi);
  private readonly avisos = inject(Avisos);
  private readonly sesion = inject(Sesion);
  private readonly dialogo = inject(MatDialog);
  private readonly ruta = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly inyector = inject(Injector);
  private readonly elemento = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly descargasApi = inject(DescargaArchivoService);
  /** El corte compartido del espacio del corte: tras decidir, sus contadores se actualizan (NAV-2). */
  private readonly corteActual = inject(CorteActual, { optional: true });

  /** El corte de la ruta {@code cortes/:corteId/estado-cuenta}. */
  readonly corteId = input.required<string>();

  /** Las fechas de los vales de cada liquidación, tal como constan en el archivo (AP-442). */
  protected readonly fechasDeLosVales = fechasDeLosVales;
  protected readonly corte = computed(() => Number(this.corteId()));
  protected readonly vista = signal<EstadoDeCuentaDeLaApi | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly puedeOperar = signal(false);
  protected readonly trabajando = signal(false);
  /**
   * Con las sumas de los vales de todas las liquidaciones, como la tabla dinámica de la analista (AP-286): «Ver el detalle
   * del cálculo» las despliega todas, también la del total del corte. La flecha de una fila cambia solo la suya.
   */
  protected readonly completa = signal(false);
  /** Las que no siguen a `completa`: desplegadas una a una, o plegadas con todas desplegadas. */
  private readonly alReves = signal<ReadonlySet<number>>(new Set());
  protected readonly rutaDelLibro = computed(() => this.api.rutaDelLibroDeCuadre(this.corte()));
  protected readonly rutaDeLaPlantilla = computed(() => this.api.rutaDeLaPlantilla(this.corte()));
  /** Por qué todavía no se puede descargar la plantilla (AP-403); nulo si ya se puede o si aún no hay datos. */
  protected readonly faltaParaLaPlantilla = computed<string | null>(() => {
    const resumen = this.vista()?.resumen;
    if (!resumen) {
      return null;
    }
    const falta = faltaParaLaPlantilla(resumen);
    switch (falta?.que) {
      case 'ESTADO_DE_CUENTA':
        return 'La plantilla se podrá descargar cuando se cargue y se decida el estado de cuenta.';
      case 'DECIDIR':
        return falta.cuantas === 1
          ? 'La plantilla se podrá descargar cuando se decida la liquidación que falta.'
          : `La plantilla se podrá descargar cuando se decidan las ${falta.cuantas} liquidaciones que faltan.`;
      case 'PAGO':
        return 'La plantilla se podrá descargar cuando el banco pague alguna liquidación.';
      default:
        return null;
    }
  });

  protected readonly colores: ColorDelSemaforo[] = [
    { codigo: 'AMARILLO', clave: 'amarillo' },
    { codigo: 'ROJO', clave: 'rojo' },
    { codigo: 'VERDE', clave: 'verde' },
    { codigo: 'GRIS', clave: 'gris' },
  ];
  /** Los chips del semáforo, con cuántas liquidaciones tiene cada color según el resumen del backend. */
  protected readonly opcionesDelSemaforo = computed<OpcionDeFiltro[]>(() => {
    const resumen = this.vista()?.resumen;
    const semaforo = resumen?.semaforo;
    return [
      ...(resumen && resumen.propuestas > 0
        ? [{ valor: 'POR_CONFIRMAR', texto: 'Por confirmar', conteo: resumen.propuestas }]
        : []),
      { valor: '', texto: 'Todas' },
      ...conLasVaciasAlFinal(
        this.colores.map((color) => ({
          valor: color.codigo,
          texto: estadoLegible('semaforo-estado-cuenta', color.codigo).etiqueta,
          conteo: semaforo?.[color.clave],
        })),
      ),
    ];
  });
  /** De dónde sale la fecha de pago que se muestra (AP-285). */
  protected readonly origenes: Record<OrigenFechaPago, string> = {
    ESTADO_DE_CUENTA: 'estado de cuenta',
    LIQUIDADOR: 'archivo del liquidador',
  };

  /** Lo que se está mirando: las que esperan confirmación, un color o, sin filtro, todas. Viene de la dirección. */
  private readonly enLaDireccion = leerLista(this.ruta.snapshot.queryParamMap, LISTA_EN_LA_DIRECCION);
  protected readonly filtro = signal<FiltroDeLiquidaciones>(this.enLaDireccion.resultado as FiltroDeLiquidaciones);

  /** Los grupos por resultado como tarjetas de filtro, con el conteo del servidor (UXC-27). */
  protected readonly grupos = computed<GrupoDeLista[]>(() =>
    this.opcionesDelSemaforo()
      .filter((opcion) => opcion.valor !== '')
      .map((opcion) => ({
        valor: opcion.valor,
        etiqueta: opcion.texto,
        cantidad: opcion.conteo ?? null,
        pideAccion: opcion.valor === 'POR_CONFIRMAR' || opcion.valor === 'AMARILLO' || opcion.valor === 'ROJO' ? (opcion.conteo ?? 0) > 0 : false,
      })),
  );

  /** El control del corte con las cifras del servidor (UXC-25). */
  protected readonly cifrasDelControl = computed<CifraDelControl[]>(() => {
    const totales = this.vista()?.resumen.totales;
    if (!totales) {
      return [];
    }
    return [
      { etiqueta: 'Valor a pagar de las liquidaciones', valor: formatearImporte(totales.valorEsperado), detalle: 'Lo que debe llegar al banco' },
      { etiqueta: 'Acreditado a esas liquidaciones', valor: formatearImporte(totales.acreditado), detalle: 'Según el estado de cuenta' },
      { etiqueta: 'Diferencia', valor: formatearImporte(totales.diferencia), diferencia: totales.diferencia, detalle: 'Acreditado − valor a pagar', destacada: !totales.cuadra },
    ];
  });
  protected readonly veredicto = computed(() => {
    const resumen = this.vista()?.resumen;
    if (!resumen) {
      return '';
    }
    if (resumen.totales.cuadra && resumen.propuestas > 0) {
      return 'Los montos cuadran';
    }
    return resumen.totales.cuadra
      ? 'Cuadra: lo acreditado es igual al valor a pagar de las liquidaciones'
      : 'No cuadra: lo acreditado no es igual al valor a pagar de las liquidaciones';
  });

  /**
   * La diferencia de la fila se destaca solo si el servidor dice que hay una que decidir: el semáforo en amarillo
   * («Decidir») o un resultado de diferencia. El panel no compara importes (UXR-01).
   */
  protected readonly conDiferencia = (linea: LiquidacionContraEstadoDeCuenta): boolean =>
    linea.semaforo === 'AMARILLO' || CON_DIFERENCIA.has(linea.resultado);

  /** Las columnas que siguen a «Diferencia»: el pie de totales las ocupa con su veredicto. */
  protected readonly columnasTrasLaDiferencia = computed(
    () => 4 + (this.conSemaforo() ? 1 : 0) + (this.columnas().has('acciones') ? 1 : 0),
  );

  /** La liquidación del panel lateral, siempre la de la última lectura (UXM-25). */
  private readonly idAbierto = signal<number | null>(null);
  protected readonly liquidacionAbierta = computed(
    () => this.vista()?.liquidaciones.find((linea) => linea.liquidacionId === this.idAbierto()) ?? null,
  );
  /** Lo que se decide dentro del panel, y de qué liquidación (M07, N12). */
  protected readonly paso = signal<PasoDeLaLiquidacion | null>(null);
  private readonly formularioDelPaso = viewChild<FormularioDelPaso>('formularioDelPaso');
  /** Lo que se acaba de decidir, en palabras: el panel lo dice con la liquidación al día. */
  protected readonly hecho = signal<string | null>(null);
  protected readonly siguientePorDecidir = signal<LiquidacionContraEstadoDeCuenta | null>(null);
  /** El error de «Confirmar» desde el pie del panel, dentro de él. */
  protected readonly errorDelPanel = signal<Diagnostico | null>(null);
  /** El índice que tenía la recién tratada: si sale de la tabla, por ahí se sigue. */
  private readonly lugarDeLaTratada = signal<number | null>(null);
  /** La liquidación anterior y la siguiente a la del panel, en la página visible (M08). */
  protected readonly vecinos = computed(() =>
    vecinosDe(this.lineasDeLaPagina(), (linea) => linea.liquidacionId === this.idAbierto(), this.lugarDeLaTratada()),
  );
  protected readonly tituloDeLaLiquidacion = computed(() => {
    const linea = this.liquidacionAbierta();
    return linea
      ? `${linea.numeroLiquidacion ?? linea.liquidacionId} · ${estadoLegible('estado-cuenta', linea.resultado).etiqueta}`
      : '';
  });
  protected readonly accionesDelPanel = computed(() => {
    const linea = this.liquidacionAbierta();
    return linea ? this.accionesDe(linea, true) : null;
  });

  /** El error de una acción, junto a su fila (UX-03 UXS-07). */
  protected readonly errorDeFila = signal<{ liquidacionId: number; diagnostico: Diagnostico } | null>(null);

  /** Las descargas de la pantalla, con su nombre y su error explicado (UXA-21; UXC-31). */
  protected readonly descargas = computed<Descarga[]>(() => [
    { clave: 'libro', texto: 'Libro de cuadre', formato: 'Excel' },
    ...(this.puedeOperar() && this.vista() !== null && this.faltaParaLaPlantilla() === null
      ? [{ clave: 'plantilla', texto: 'Plantilla', formato: 'Excel' }]
      : []),
  ]);
  protected readonly preparando = signal<string | null>(null);
  protected readonly errorDeDescarga = signal<Diagnostico | null>(null);
  protected readonly lineas = computed(() => {
    const filtro = this.filtro();
    const liquidaciones = this.vista()?.liquidaciones ?? [];
    if (filtro === null) {
      return liquidaciones;
    }
    return filtro === 'POR_CONFIRMAR'
      ? liquidaciones.filter((linea) => linea.resultado === 'PROPUESTA')
      : liquidaciones.filter((linea) => linea.semaforo === filtro);
  });
  /** Con el filtro por resultado, la columna del semáforo sobra (AP-372). */
  protected readonly conSemaforo = computed(() => this.filtro() !== 'POR_CONFIRMAR');

  /** La página de la tabla, de 20 en 20. */
  protected readonly pagina = signal(this.enLaDireccion.pagina);
  protected readonly lineasDeLaPagina = computed(() =>
    this.lineas().slice(this.pagina() * LIQUIDACIONES_POR_PAGINA, (this.pagina() + 1) * LIQUIDACIONES_POR_PAGINA),
  );
  /**
   * Los metadatos de la página. El total es el del backend para el filtro: las propuestas o el conteo del color; sin
   * filtro, las liquidaciones que trajo. El «1–20» sale del número y el tamaño de la página (I2-D8).
   */
  protected readonly metadatosDeLaPagina = computed<MetadatosDePagina>(() => {
    const resumen = this.vista()?.resumen;
    const filtro = this.filtro();
    const color = this.colores.find((candidato) => candidato.codigo === filtro);
    const total =
      filtro === 'POR_CONFIRMAR'
        ? (resumen?.propuestas ?? 0)
        : color && resumen
          ? resumen.semaforo[color.clave]
          : (this.vista()?.liquidaciones.length ?? 0);
    return {
      page: this.pagina(),
      size: LIQUIDACIONES_POR_PAGINA,
      totalElements: total,
      totalPages: Math.ceil(total / LIQUIDACIONES_POR_PAGINA),
    };
  });
  protected readonly nombreDeLaPagina = computed(() =>
    this.filtro() === 'POR_CONFIRMAR' ? 'liquidaciones por confirmar' : 'liquidaciones',
  );

  /** Los cruces elegidos para confirmarlos en bloque. */
  protected readonly elegidos = signal<ReadonlySet<number>>(new Set());
  /** Las de la página que se pueden elegir: las que cuadran, si quien mira puede operar. */
  protected readonly elegiblesDeLaPagina = computed(() =>
    this.puedeOperar() ? this.lineasDeLaPagina().filter(cuadra) : [],
  );
  protected readonly todaLaPaginaElegida = computed(() => {
    const elegibles = this.elegiblesDeLaPagina();
    return elegibles.length > 0 && elegibles.every((linea) => this.elegidos().has(linea.cruceBancarioId as number));
  });
  protected readonly parteDeLaPaginaElegida = computed(
    () =>
      !this.todaLaPaginaElegida() &&
      this.elegiblesDeLaPagina().some((linea) => this.elegidos().has(linea.cruceBancarioId as number)),
  );
  protected readonly sePuedeElegir = cuadra;
  /** Lo que dejó el último bloque: las que no entraron, con su motivo. */
  protected readonly omitidos = signal<ConfirmacionEnBloque['omitidos']>([]);
  /** Ya hay cruces: «Cruzar» pasa a ser «Volver a cruzar», salvo que queden liquidaciones por cruzar. */
  protected readonly yaSeCruzo = computed(() => {
    const vista = this.vista();
    return (
      vista !== null &&
      vista.resumen.porCruzar === 0 &&
      vista.liquidaciones.some((linea) => linea.cruceBancarioId !== null)
    );
  });
  /** Se cruzó en esta visita: si quedan cruces por confirmar, lo dice una alerta con «Revisar» (N06). */
  protected readonly recienCruzado = signal(false);
  /**
   * La única acción rellena de la pantalla, la que hace avanzar (N03): la selección en curso; con la etapa lista, ir a
   * conciliar; si no, cruzar, confirmar las que cuadran y, por último, elegir el pago de la primera por revisar.
   */
  protected readonly principal = computed<'elegidas' | 'etapa' | 'cruzar' | 'elegir-el-pago' | null>(() => {
    const vista = this.vista();
    if (this.elegidos().size > 0) {
      return 'elegidas';
    }
    if (vista?.resumen.bancoListo && vista.liquidaciones.length > 0) {
      return 'etapa';
    }
    if (!this.yaSeCruzo()) {
      return 'cruzar';
    }
    if ((vista?.resumen.porConfirmarExactos ?? 0) > 0) {
      return 'etapa';
    }
    return this.porRevisar().length > 0 ? 'elegir-el-pago' : null;
  });
  private primeraCarga = true;
  /** La liquidación que pide la dirección al llegar (M08). */
  private readonly pedida = Number(this.ruta.snapshot.queryParamMap.get('liquidacion'));
  /**
   * «Acciones» solo si quien mira puede operar y alguna liquidación a la vista tiene algo que decidir: una propuesta o
   * varias acreditaciones posibles (plan de la iteración 2, 1.11).
   */
  protected readonly columnas = computed(() =>
    columnasConDatos(this.puedeOperar() ? this.lineas() : [], {
      acciones: (linea) =>
        linea.resultado === 'PROPUESTA' || (linea.resultado === 'COLISION' && linea.creditos !== null),
    }),
  );
  /**
   * Los resultados con casos, con el conteo del servidor, y los que están en 0 en una línea (plan de la iteración 2,
   * 1.12). Solo se separan los ceros: no se cuenta ni se suma nada.
   */
  protected readonly resultados = computed(() => {
    const resumen = this.vista()?.resumen;
    if (!resumen) {
      return { conCasos: [], sinCasos: null };
    }
    const conCasos = RESULTADOS.filter((resultado) => resultado.conteo(resumen) > 0).map((resultado) => ({
      nombre: resultado.nombre,
      conteo: resultado.conteo(resumen),
    }));
    const sinCasos = RESULTADOS.filter((resultado) => resultado.conteo(resumen) === 0).map((resultado) =>
      resultado.nombre.toLowerCase(),
    );
    return { conCasos, sinCasos: sinCasos.length === 0 ? null : `${enumerar(sinCasos)}.` };
  });

  /** La búsqueda en los créditos sin liquidación, por concepto o documento, sobre la lista que ya llegó (I2-D9). */
  protected readonly busquedaDeCreditos = new FormControl('', { nonNullable: true });
  private readonly textoDeCreditos = toSignal(
    this.busquedaDeCreditos.valueChanges.pipe(map((texto) => sinTildes(texto.trim()))),
    { initialValue: '' },
  );
  private readonly creditosAMostrar = signal(CREDITOS_POR_VEZ);
  private readonly creditosQueCoinciden = computed(() => {
    const texto = this.textoDeCreditos();
    const creditos = this.vista()?.creditosSinLiquidacion ?? [];
    return texto === ''
      ? creditos
      : creditos.filter((credito) =>
          [credito.concepto, credito.documento].some((campo) => campo !== null && sinTildes(campo).includes(texto)),
        );
  });
  /** Las primeras 20, y 20 más cada vez; no se dice cuántas coinciden (I2-D9). */
  protected readonly creditosVisibles = computed(() => this.creditosQueCoinciden().slice(0, this.creditosAMostrar()));
  protected readonly hayMasCreditos = computed(() => this.creditosQueCoinciden().length > this.creditosAMostrar());

  /** Las que tienen varias acreditaciones posibles, con sus créditos, para que una persona decida (AP-296). */
  protected readonly porRevisar = computed(() =>
    (this.vista()?.liquidaciones ?? []).filter((linea) => linea.resultado === 'COLISION' && linea.creditos !== null),
  );

  constructor() {
    // Una búsqueda nueva vuelve a las primeras 20
    this.busquedaDeCreditos.valueChanges.subscribe(() => this.creditosAMostrar.set(CREDITOS_POR_VEZ));
  }

  protected mostrarMasCreditos(): void {
    this.creditosAMostrar.update((cuantos) => cuantos + CREDITOS_POR_VEZ);
  }

  async ngOnInit(): Promise<void> {
    this.puedeOperar.set(this.sesion.tieneRol(OPERAN));
    await this.cargar();
  }

  protected async cruzar(): Promise<void> {
    await this.hacer(null, async () => {
      const resumen = await firstValueFrom(this.api.cruzar(this.corte()));
      this.recienCruzado.set(true);
      if (resumen.propuestas === 0) {
        this.avisos.exito('Se cruzó con el estado de cuenta: no hay cruces por confirmar.');
      }
    });
  }

  protected async confirmar(linea: LiquidacionContraEstadoDeCuenta): Promise<void> {
    await this.hacer(linea, async () => {
      const tratada = await firstValueFrom(this.api.confirmar(linea.cruceBancarioId as number));
      this.avisos.exito(`Liquidación ${tratada.numeroLiquidacion ?? tratada.liquidacionId} conciliada con el banco.`);
    });
  }

  /**
   * Lo que se puede decidir de una liquidación, según lo que dice el servidor de ella: la acción a la vista y las demás,
   * que van en «Más acciones» (DESIGN.md, Tablas financieras, regla 6). Nulo si no hay nada que decidir.
   */
  protected accionesDe(
    linea: LiquidacionContraEstadoDeCuenta,
    enElPanel = false,
  ): { principal: AccionDeFila; demas: AccionDeFila[] } | null {
    if (!this.puedeOperar()) {
      return null;
    }
    const accion = (texto: string, ejecutar: () => void, destructiva = false): AccionDeFila => ({
      texto,
      destructiva,
      deshabilitada: this.trabajando(),
      ejecutar,
    });
    const decidir = (texto: string, decision: PasoDeLaLiquidacion['decision'], destructiva = false): AccionDeFila =>
      accion(texto, () => this.decidir({ linea, decision, desde: texto }), destructiva);
    if (linea.resultado === 'PROPUESTA') {
      return linea.semaforo === 'AMARILLO'
        ? {
            principal: decidir('Aceptar con diferencia', 'ACEPTAR'),
            demas: [decidir('No es este pago', 'RECHAZAR', true)],
          }
        : {
            principal: accion('Confirmar', () => void (enElPanel ? this.confirmarEnElPanel(linea) : this.confirmar(linea))),
            demas: [decidir('Rechazar', 'RECHAZAR', true)],
          };
    }
    if (linea.resultado === 'COLISION' && linea.creditos) {
      return {
        principal: decidir('Elegir el pago', 'ELEGIR'),
        demas: [decidir('Ninguno es el pago', 'NINGUNO', true)],
      };
    }
    return null;
  }

  protected verLiquidacion(linea: LiquidacionContraEstadoDeCuenta): void {
    this.dejarElPaso(() => this.abrirLiquidacion(linea));
  }

  /** M07, N12: decidir, en el panel de la liquidación. Desde la fila o la alerta, lo abre con el paso. */
  private decidir(paso: PasoDeLaLiquidacion): void {
    this.dejarElPaso(() => this.abrirLiquidacion(paso.linea, paso));
  }

  /**
   * «Revisar» de la alerta y «Siguiente por decidir»: la liquidación, también a la vista en la tabla (M04). Con varias
   * acreditaciones, ya con «Elegir el pago»; si hay que aceptar o rechazar, con las dos acciones y sin elegir por nadie.
   */
  protected revisar(linea: LiquidacionContraEstadoDeCuenta): void {
    this.dejarElPaso(() => {
      this.mostrarEnLaTabla(linea);
      const conElPaso = this.puedeOperar() && linea.resultado === 'COLISION';
      this.abrirLiquidacion(linea, conElPaso ? { linea, decision: 'ELEGIR', desde: 'Elegir el pago' } : null);
      if (!conElPaso) {
        this.enfocarEnElPanel('.controles > button', true);
      }
    });
  }

  private abrirLiquidacion(linea: LiquidacionContraEstadoDeCuenta, paso: PasoDeLaLiquidacion | null = null): void {
    this.lugarDeLaTratada.set(null);
    this.hecho.set(null);
    this.errorDelPanel.set(null);
    this.idAbierto.set(linea.liquidacionId);
    this.paso.set(paso);
    this.guardarEnLaDireccion(true);
  }

  /** Si el filtro o la página no la muestran, la tabla pasa a su grupo del semáforo y a su página. */
  private mostrarEnLaTabla(linea: LiquidacionContraEstadoDeCuenta): void {
    const esElla = (una: LiquidacionContraEstadoDeCuenta) => una.liquidacionId === linea.liquidacionId;
    if (!this.lineas().some(esElla)) {
      this.filtro.set(linea.semaforo);
    }
    this.pagina.set(Math.max(0, Math.floor(this.lineas().findIndex(esElla) / LIQUIDACIONES_POR_PAGINA)));
  }

  /** «Cancelar» o Esc: el panel vuelve a sus acciones, con el foco en la que abrió el paso. */
  protected cancelarElPaso(): void {
    const desde = this.paso()?.desde;
    this.paso.set(null);
    this.enfocarEnElPanel(`[data-accion="${desde}"]`);
  }

  /** «Confirmar» desde el pie del panel: lo hecho o el error se dicen en él, que puede tapar la tabla. */
  private async confirmarEnElPanel(linea: LiquidacionContraEstadoDeCuenta): Promise<void> {
    this.trabajando.set(true);
    this.errorDelPanel.set(null);
    this.hecho.set(null);
    try {
      const tratada = await firstValueFrom(this.api.confirmar(linea.cruceBancarioId as number));
      await this.ponerAlDia(linea, `Liquidación ${tratada.numeroLiquidacion ?? tratada.liquidacionId} conciliada con el banco.`);
    } catch (error) {
      this.errorDelPanel.set(diagnosticoDe(error));
      this.trabajando.set(false);
    }
  }

  /** Se decidió en el paso. */
  protected async alDecidir(mensaje: string): Promise<void> {
    const linea = this.paso()?.linea;
    if (linea) {
      await this.ponerAlDia(linea, mensaje);
    }
  }

  /** La tabla y los contadores se vuelven a leer, y el panel dice qué se hizo y cuál sigue. */
  private async ponerAlDia(linea: LiquidacionContraEstadoDeCuenta, mensaje: string): Promise<void> {
    this.trabajando.set(true);
    this.errorDeFila.set(null);
    this.error.set(null);
    this.lugarDeLaTratada.set(this.lineasDeLaPagina().findIndex((una) => una.liquidacionId === linea.liquidacionId));
    await this.cargar();
    void this.corteActual?.recargar().catch(() => undefined);
    this.trabajando.set(false);
    this.paso.set(null);
    this.hecho.set(mensaje);
    this.siguientePorDecidir.set(this.laSiguienteA(linea));
    this.enfocarEnElPanel('[data-siguiente]', true);
  }

  /** Otra liquidación que espera una decisión: antes, una del mismo tipo que la recién tratada. */
  private laSiguienteA(tratada: LiquidacionContraEstadoDeCuenta): LiquidacionContraEstadoDeCuenta | null {
    const esperan = (this.vista()?.liquidaciones ?? []).filter(
      (una) => una.liquidacionId !== tratada.liquidacionId && this.accionesDe(una) !== null,
    );
    return esperan.find((una) => una.resultado === tratada.resultado) ?? esperan[0] ?? null;
  }

  /** Deja la liquidación o pasa a otra: si el paso tiene un texto escrito, lo avisa antes. */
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

  protected cerrarLiquidacion(): void {
    this.dejarElPaso(() => {
      this.paso.set(null);
      this.hecho.set(null);
      this.errorDelPanel.set(null);
      this.idAbierto.set(null);
      this.guardarEnLaDireccion(true);
    });
  }

  /** El foco, a un control del panel cuando ya esté pintado, o a «Cerrar» si no está. */
  private enfocarEnElPanel(selector: string, desdeArriba = false): void {
    afterNextRender(
      () => {
        const panel = this.elemento.nativeElement.querySelector<HTMLElement>('conc-panel-lateral aside');
        const destino = panel?.querySelector<HTMLElement>(selector) ?? panel?.querySelector<HTMLElement>('.controles > button');
        if (desdeArriba && panel) {
          panel.scrollTop = 0;
        }
        destino?.focus({ preventScroll: true });
      },
      { injector: this.inyector },
    );
  }

  protected conCalculo(liquidacionId: number): boolean {
    return this.completa() !== this.alReves().has(liquidacionId);
  }

  protected alternarCalculo(liquidacionId: number): void {
    this.alReves.update((actuales) => {
      const nuevas = new Set(actuales);
      if (!nuevas.delete(liquidacionId)) {
        nuevas.add(liquidacionId);
      }
      return nuevas;
    });
  }

  protected verTodosLosCalculos(todos: boolean): void {
    this.completa.set(todos);
    this.alReves.set(new Set());
  }

  protected filtrarPorChip(valor: string | null): void {
    const color = this.colores.find((candidato) => candidato.codigo === valor);
    this.filtro.set(valor === 'POR_CONFIRMAR' ? 'POR_CONFIRMAR' : (color?.codigo ?? null));
    this.pagina.set(0);
    this.guardarEnLaDireccion();
  }

  protected irAPagina(pagina: number): void {
    this.pagina.set(pagina);
    this.guardarEnLaDireccion();
  }

  private guardarEnLaDireccion(sinEntradaNueva = false): void {
    void this.router.navigate([], {
      relativeTo: this.ruta,
      queryParams: {
        ...escribirLista({ resultado: this.filtro(), pagina: this.pagina() }, LISTA_EN_LA_DIRECCION),
        liquidacion: this.idAbierto(),
      },
      queryParamsHandling: 'merge',
      replaceUrl: sinEntradaNueva,
    });
  }

  protected async descargar(clave: string): Promise<void> {
    this.preparando.set(clave);
    this.errorDeDescarga.set(null);
    try {
      await this.descargasApi.descargar(
        clave === 'libro' ? this.rutaDelLibro() : this.rutaDeLaPlantilla(),
        clave === 'libro' ? 'libro-de-cuadre.xlsx' : 'plantilla.xlsx',
      );
    } catch (error) {
      this.errorDeDescarga.set(diagnosticoDe(error));
    } finally {
      this.preparando.set(null);
    }
  }

  /** «Revisar una por una»: la tabla con las que esperan confirmación, desde la primera página. */
  protected revisarUnaPorUna(): void {
    this.filtro.set('POR_CONFIRMAR');
    this.pagina.set(0);
    this.guardarEnLaDireccion();
    const titulo = document.getElementById('titulo-liquidaciones');
    titulo?.scrollIntoView?.({ block: 'start' });
    titulo?.focus();
  }

  protected elegir(linea: LiquidacionContraEstadoDeCuenta, elegida: boolean): void {
    const cruce = linea.cruceBancarioId as number;
    this.elegidos.update((actuales) => {
      const nuevos = new Set(actuales);
      if (elegida) {
        nuevos.add(cruce);
      } else {
        nuevos.delete(cruce);
      }
      return nuevos;
    });
  }

  /** La casilla de la cabecera: elige o quita todas las de esta página que cuadran. */
  protected elegirLaPagina(elegida: boolean): void {
    for (const linea of this.elegiblesDeLaPagina()) {
      this.elegir(linea, elegida);
    }
  }

  protected quitarLaSeleccion(): void {
    this.elegidos.set(new Set());
  }

  /** «Confirmar las N que cuadran»: todas las del corte, con el conteo y el monto del backend. */
  protected async confirmarLasQueCuadran(): Promise<void> {
    const resumen = this.vista()?.resumen;
    if (!resumen) {
      return;
    }
    await this.confirmarEnBloque({
      tipo: 'todas',
      cuantas: resumen.porConfirmarExactos,
      monto: resumen.montoPorConfirmarExactos,
      confirmar: () => firstValueFrom(this.api.confirmarExactos(this.corte())),
    });
  }

  /** «Confirmar las N elegidas»: solo esas; el backend vuelve a comprobar que cuadran. */
  protected async confirmarLasElegidas(): Promise<void> {
    const elegidos = this.elegidos();
    const lineas = (this.vista()?.liquidaciones ?? []).filter((linea) =>
      elegidos.has(linea.cruceBancarioId as number),
    );
    await this.confirmarEnBloque({
      tipo: 'elegidas',
      lineas,
      confirmar: () => firstValueFrom(this.api.confirmarExactos(this.corte(), [...elegidos])),
    });
  }

  private async confirmarEnBloque(que: QueConfirmar): Promise<void> {
    let fallo = false;
    const hecho = await abrirDialogo<ConfirmarEnBloque, QueConfirmar, ConfirmacionEnBloque>(this.dialogo, ConfirmarEnBloque, 'pequeno', {
      ...que,
      confirmar: async () => {
        fallo = false;
        try {
          return await que.confirmar();
        } catch (error) {
          fallo = true;
          throw error;
        }
      },
    });
    if (!hecho) {
      if (fallo) {
        // Todo o nada: no se confirmó ninguna (409), porque algo cambió. Se dijo en la ventana; la tabla se vuelve a leer
        this.omitidos.set([]);
        await this.cargar();
      }
      return;
    }
    this.avisos.exito(
      hecho.confirmados === 1
        ? '1 liquidación confirmada y conciliada con el banco.'
        : `${hecho.confirmados} liquidaciones confirmadas y conciliadas con el banco.`,
    );
    this.omitidos.set(hecho.omitidos);
    this.error.set(null);
    this.elegidos.set(new Set());
    this.trabajando.set(true);
    try {
      await this.cargar();
    } finally {
      this.trabajando.set(false);
    }
  }

  /** Aceptar con diferencia, rechazar o decir que ninguno es el pago, con su motivo y los textos de siempre (UXC-10). */
  protected readonly pasoConMotivo = computed<DatosDelPasoConMotivo | null>(() => {
    const paso = this.paso();
    if (!paso || paso.decision === 'ELEGIR') {
      return null;
    }
    const { linea } = paso;
    const numero = linea.numeroLiquidacion ?? linea.liquidacionId;
    if (paso.decision === 'ACEPTAR') {
      return {
        titulo: 'Aceptar con diferencia',
        consecuencia:
          'La liquidación queda conciliada con el banco con esta diferencia. No se registra ningún asiento contable, y la ' +
          'diferencia sigue en el reporte para el banco.',
        objeto: [
          `Valor a pagar: ${formatearImporte(linea.valorEsperado)}`,
          `Monto acreditado: ${formatearImporte(linea.acreditacion?.monto)}`,
          `Diferencia: ${formatearImporte(linea.diferencia)}`,
        ],
        accion: 'Aceptar con diferencia',
        destructiva: false,
        etiqueta: 'Justificación',
        guardar: async (justificacion) => {
          await conDiagnostico(this.api.confirmar(linea.cruceBancarioId as number, justificacion));
          return `Liquidación ${numero} conciliada con una diferencia aceptada.`;
        },
      };
    }
    if (paso.decision === 'RECHAZAR') {
      return {
        titulo: 'Rechazar el cruce',
        consecuencia: 'La acreditación no se asigna a esta liquidación y el par no se vuelve a proponer. Queda quién y por qué.',
        accion: 'Rechazar',
        destructiva: true,
        guardar: async (motivo) => {
          await conDiagnostico(this.api.rechazar(linea.cruceBancarioId as number, motivo));
          return `Cruce de la liquidación ${numero} rechazado.`;
        },
      };
    }
    return {
      titulo: 'Ninguno es el pago',
      consecuencia:
        `Los ${linea.creditos?.movimientos?.length ?? 0} créditos posibles quedan descartados para la liquidación ` +
        `${numero}, que queda sin acreditación: sus vales siguen esperando al banco. Queda quién y por qué.`,
      accion: 'Ninguno es el pago',
      destructiva: true,
      guardar: async (motivo) => {
        await conDiagnostico(this.api.decidirAcreditacion(linea.liquidacionId, { decision: 'NINGUNA', motivo }));
        return `Créditos descartados para la liquidación ${numero}: sus vales esperan al banco.`;
      },
    };
  });

  /** El pago llegó en varios créditos, propuestos o confirmados (AP-296). */
  protected pagoEnVarios(linea: LiquidacionContraEstadoDeCuenta): boolean {
    return linea.creditos !== null && linea.resultado !== 'COLISION' && !this.descartados(linea);
  }

  /** Una persona dijo que ninguno de sus créditos posibles es el pago (AP-296). */
  protected descartados(linea: LiquidacionContraEstadoDeCuenta): boolean {
    return linea.creditos !== null && (linea.resultado === 'SIN_ACREDITACION' || linea.resultado === 'PENDIENTE_LEGITIMO');
  }

  /** Lo acreditado que se muestra: el único crédito o la suma del pago en varios, ambos del backend. */
  protected montoAcreditado(linea: LiquidacionContraEstadoDeCuenta): Dinero | null {
    if (linea.acreditacion) {
      return linea.acreditacion.monto;
    }
    return this.pagoEnVarios(linea) ? (linea.creditos?.suma ?? null) : null;
  }

  /**
   * Una acción: mientras dura, los botones conservan el foco (UXK-12). Si es de una liquidación, el error se muestra
   * junto a su fila y, al terminar, el foco sigue en la tabla; tras la acción, los contadores del corte se actualizan.
   */
  private async hacer(linea: LiquidacionContraEstadoDeCuenta | null, accion: () => Promise<void>): Promise<void> {
    const indice = linea ? this.lineasDeLaPagina().findIndex((una) => una.liquidacionId === linea.liquidacionId) : -1;
    this.trabajando.set(true);
    this.errorDeFila.set(null);
    try {
      await accion();
      this.error.set(null);
      await this.cargar();
      void this.corteActual?.recargar().catch(() => undefined);
      if (linea) {
        this.enfocarDespues(linea.liquidacionId, indice);
      }
    } catch (error) {
      if (linea) {
        this.errorDeFila.set({ liquidacionId: linea.liquidacionId, diagnostico: diagnosticoDe(error) });
      } else {
        this.error.set(diagnosticoDe(error));
      }
    } finally {
      this.trabajando.set(false);
    }
  }

  /**
   * Tras decidir una liquidación, el foco no vuelve al principio (UXA-03; UXK-12): se queda en su fila si sigue en la
   * tabla, o pasa a la que ocupa ahora su lugar; si no queda ninguna, al título de la tabla.
   */
  private enfocarDespues(liquidacionId: number, indice: number): void {
    afterNextRender(
      () => {
        const tabla = this.elemento.nativeElement;
        const filas = Array.from(tabla.querySelectorAll<HTMLElement>('tbody tr[data-liquidacion]'));
        const misma = filas.find((fila) => fila.dataset['liquidacion'] === String(liquidacionId));
        const destino = misma ?? filas[Math.min(Math.max(indice, 0), filas.length - 1)];
        const enfocable = destino?.querySelector<HTMLElement>('td.acciones button') ?? destino?.querySelector<HTMLElement>('th[scope="row"]');
        if (enfocable) {
          if (!enfocable.matches('button')) {
            enfocable.setAttribute('tabindex', '-1');
          }
          enfocable.focus();
        } else {
          tabla.querySelector<HTMLElement>('#titulo-liquidaciones')?.focus();
        }
      },
      { injector: this.inyector },
    );
  }

  private async cargar(): Promise<void> {
    try {
      const vista = await firstValueFrom(this.api.vista(this.corte()));
      // La primera vez abre en las que esperan confirmación, si hay alguna (AP-372), salvo que la dirección diga otra cosa
      if (this.primeraCarga && vista.resumen.propuestas > 0 && this.enLaDireccion.resultado === null) {
        this.filtro.set('POR_CONFIRMAR');
      }
      this.vista.set(vista);
      const pedida = this.primeraCarga ? vista.liquidaciones.find((linea) => linea.liquidacionId === this.pedida) : undefined;
      if (pedida) {
        this.mostrarEnLaTabla(pedida);
        this.idAbierto.set(pedida.liquidacionId);
      }
      this.primeraCarga = false;
      // Lo elegido que ya no cuadra (confirmado o tratado por otra persona) deja de estarlo
      const queCuadran = new Set(vista.liquidaciones.filter(cuadra).map((linea) => linea.cruceBancarioId as number));
      this.elegidos.update((actuales) => new Set([...actuales].filter((cruce) => queCuadran.has(cruce))));
      if (this.pagina() > 0 && this.pagina() >= this.metadatosDeLaPagina().totalPages) {
        this.pagina.set(0);
      }
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }
}
