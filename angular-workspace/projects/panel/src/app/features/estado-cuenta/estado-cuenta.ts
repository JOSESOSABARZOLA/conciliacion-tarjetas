import { Cargando } from '../../shared/cargando/cargando';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Icono } from '../../shared/icono/icono';
import { Avisos } from '../../core/avisos/avisos';
import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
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
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { ChipsDeFiltro, OpcionDeFiltro, conLasVaciasAlFinal } from '../../shared/chips-de-filtro/chips-de-filtro';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { estadoLegible } from '../../shared/estado/catalogo-de-estados';
import { AceptarConDiferencia } from './aceptar-con-diferencia';
import { ElegirElPago, PagoElegido } from './elegir-el-pago';
import { NingunoEsElPago } from './ninguno-es-el-pago';
import { RechazarCruce } from './rechazar-cruce';
import { contextoDelCorte, CortesConocidos, tituloConLiquidador } from '../../core/marco/cortes-conocidos';
import { columnasConDatos } from '../../shared/tablas/columnas-con-datos';
import { MetadatosDePagina, Paginacion } from '../../shared/paginacion/paginacion';
import { ConfirmarEnBloque, QueConfirmar, ResultadoDelBloque } from './confirmar-en-bloque';
import { EtapaBanco } from './etapa-banco';
import { ANCHO_DE_DIALOGO } from '../../shared/medidas/medidas';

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
/** Cuántos créditos sin liquidación se muestran de una vez (I2-D9). */
const CREDITOS_POR_VEZ = 20;

/** Cuántas liquidaciones se muestran por página (AP-372). */
const LIQUIDACIONES_POR_PAGINA = 20;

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
    ChipsDeFiltro,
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
export class EstadoCuenta implements OnInit {
  private readonly api = inject(EstadoDeCuentaApi);
  private readonly avisos = inject(Avisos);
  private readonly sesion = inject(Sesion);
  private readonly dialogo = inject(MatDialog);

  /** El corte de la ruta {@code cortes/:corteId/estado-cuenta}. */
  readonly corteId = input.required<string>();

  protected readonly corte = computed(() => Number(this.corteId()));
  private readonly cortesConocidos = inject(CortesConocidos);
  /** El título y el contexto con el liquidador y las fechas del corte, como el prototipo (iteración 2, 1.6). */
  protected readonly titulo = computed(() =>
    tituloConLiquidador('Estado de cuenta', this.cortesConocidos.delCorte(this.corte())),
  );
  protected readonly contexto = computed(() =>
    contextoDelCorte(this.cortesConocidos.delCorte(this.corte()), 'las liquidaciones frente a lo que acreditó el banco'),
  );
  protected readonly vista = signal<EstadoDeCuentaDeLaApi | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly puedeOperar = signal(false);
  protected readonly trabajando = signal(false);
  /** Con las sumas de los vales de cada liquidación, como la tabla dinámica de la analista (AP-286). */
  protected readonly completa = signal(false);
  protected readonly rutaDelLibro = computed(() => this.api.rutaDelLibroDeCuadre(this.corte()));
  protected readonly rutaDeLaPlantilla = computed(() => this.api.rutaDeLaPlantilla(this.corte()));
  /** Por qué todavía no se puede descargar la plantilla (AP-403); nulo si ya se puede o si aún no hay datos. */
  protected readonly faltaParaLaPlantilla = computed<string | null>(() => {
    const resumen = this.vista()?.resumen;
    if (!resumen) {
      return null;
    }
    if (!resumen.bancoListo) {
      const faltan = resumen.liquidacionesPorDecidir;
      if (faltan === 0) {
        return 'La plantilla se podrá descargar cuando se cargue y se decida el estado de cuenta.';
      }
      return faltan === 1
        ? 'La plantilla se podrá descargar cuando se decida la liquidación que falta.'
        : `La plantilla se podrá descargar cuando se decidan las ${faltan} liquidaciones que faltan.`;
    }
    return resumen.confirmadas + resumen.confirmadasConDiferencia === 0
      ? 'La plantilla se podrá descargar cuando el banco pague alguna liquidación.'
      : null;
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

  /** Lo que se está mirando: las que esperan confirmación, un color o, sin filtro, todas. */
  protected readonly filtro = signal<FiltroDeLiquidaciones>(null);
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
  protected readonly pagina = signal(0);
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
  /** El último bloque falló: se ofrece volver a cargar el estado de cuenta. */
  protected readonly bloqueFallido = signal(false);
  /** Ya hay cruces: «Cruzar» pasa a ser «Volver a cruzar», salvo que queden liquidaciones por cruzar. */
  protected readonly yaSeCruzo = computed(() => {
    const vista = this.vista();
    return (
      vista !== null &&
      vista.resumen.porCruzar === 0 &&
      vista.liquidaciones.some((linea) => linea.cruceBancarioId !== null)
    );
  });
  private primeraCarga = true;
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
    await this.hacer(async () => {
      const resumen = await firstValueFrom(this.api.cruzar(this.corte()));
      this.avisos.exito(
        `${resumen.propuestas} ${resumen.propuestas === 1 ? 'cruce propuesto' : 'cruces propuestos'} por confirmar.`,
      );
    });
  }

  protected async confirmar(linea: LiquidacionContraEstadoDeCuenta): Promise<void> {
    await this.hacer(async () => {
      const tratada = await firstValueFrom(this.api.confirmar(linea.cruceBancarioId as number));
      this.avisos.exito(`Liquidación ${tratada.numeroLiquidacion ?? tratada.liquidacionId} conciliada con el banco.`);
    });
  }

  protected filtrarPorChip(valor: string): void {
    const color = this.colores.find((candidato) => candidato.codigo === valor);
    this.filtro.set(valor === 'POR_CONFIRMAR' ? 'POR_CONFIRMAR' : (color?.codigo ?? null));
    this.pagina.set(0);
  }

  protected irAPagina(pagina: number): void {
    this.pagina.set(pagina);
  }

  /** «Revisar una por una»: la tabla con las que esperan confirmación, desde la primera página. */
  protected revisarUnaPorUna(): void {
    this.filtro.set('POR_CONFIRMAR');
    this.pagina.set(0);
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
    const resultado = await firstValueFrom(
      this.dialogo
        .open<ConfirmarEnBloque, QueConfirmar, ResultadoDelBloque>(ConfirmarEnBloque, {
          width: ANCHO_DE_DIALOGO.mediano,
          data: que,
          autoFocus: 'first-tabbable',
          restoreFocus: true,
        })
        .afterClosed(),
    );
    if (!resultado) {
      return;
    }
    if ('error' in resultado) {
      // Todo o nada: el backend no confirmó ninguna (409); se ofrece volver a leer el estado de cuenta
      this.omitidos.set([]);
      this.error.set(diagnosticoDe(resultado.error));
      this.bloqueFallido.set(true);
      return;
    }
    const hecho = resultado.hecho;
    this.avisos.exito(
      hecho.confirmados === 1
        ? '1 liquidación confirmada y conciliada con el banco.'
        : `${hecho.confirmados} liquidaciones confirmadas y conciliadas con el banco.`,
    );
    this.omitidos.set(hecho.omitidos);
    this.bloqueFallido.set(false);
    this.error.set(null);
    this.elegidos.set(new Set());
    this.trabajando.set(true);
    try {
      await this.cargar();
    } finally {
      this.trabajando.set(false);
    }
  }

  /** Tras un bloque que no se pudo confirmar, vuelve a leer el estado de cuenta. */
  protected async volverACargar(): Promise<void> {
    this.error.set(null);
    this.bloqueFallido.set(false);
    await this.cargar();
  }

  protected async aceptarConDiferencia(linea: LiquidacionContraEstadoDeCuenta): Promise<void> {
    const justificacion = await firstValueFrom(
      this.dialogo
        .open<AceptarConDiferencia, LiquidacionContraEstadoDeCuenta, string>(AceptarConDiferencia, {
          width: ANCHO_DE_DIALOGO.mediano,
          data: linea,
        })
        .afterClosed(),
    );
    if (!justificacion) {
      return;
    }
    await this.hacer(async () => {
      const tratada = await firstValueFrom(this.api.confirmar(linea.cruceBancarioId as number, justificacion));
      this.avisos.exito(
        `Liquidación ${tratada.numeroLiquidacion ?? tratada.liquidacionId} conciliada con una diferencia aceptada.`,
      );
    });
  }

  protected async rechazar(linea: LiquidacionContraEstadoDeCuenta): Promise<void> {
    const motivo = await firstValueFrom(
      this.dialogo.open<RechazarCruce, void, string>(RechazarCruce, { width: ANCHO_DE_DIALOGO.mediano }).afterClosed(),
    );
    if (!motivo) {
      return;
    }
    await this.hacer(async () => {
      await firstValueFrom(this.api.rechazar(linea.cruceBancarioId as number, motivo));
      this.avisos.exito(`Cruce de la liquidación ${linea.numeroLiquidacion ?? linea.liquidacionId} rechazado.`);
    });
  }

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

  protected async elegirElPago(linea: LiquidacionContraEstadoDeCuenta): Promise<void> {
    const elegido = await firstValueFrom(
      this.dialogo
        .open<ElegirElPago, LiquidacionContraEstadoDeCuenta, PagoElegido>(ElegirElPago, { width: ANCHO_DE_DIALOGO.mediano, data: linea })
        .afterClosed(),
    );
    if (!elegido) {
      return;
    }
    await this.hacer(async () => {
      const tratada = await firstValueFrom(
        this.api.decidirAcreditacion(linea.liquidacionId, { decision: 'ELEGIR', ...elegido }),
      );
      this.avisos.exito(`Liquidación ${tratada.numeroLiquidacion ?? tratada.liquidacionId} conciliada con el banco.`);
    });
  }

  protected async ningunoEsElPago(linea: LiquidacionContraEstadoDeCuenta): Promise<void> {
    const motivo = await firstValueFrom(
      this.dialogo
        .open<NingunoEsElPago, LiquidacionContraEstadoDeCuenta, string>(NingunoEsElPago, { width: ANCHO_DE_DIALOGO.mediano, data: linea })
        .afterClosed(),
    );
    if (!motivo) {
      return;
    }
    await this.hacer(async () => {
      await firstValueFrom(this.api.decidirAcreditacion(linea.liquidacionId, { decision: 'NINGUNA', motivo }));
      this.avisos.exito(
        `Créditos descartados para la liquidación ${linea.numeroLiquidacion ?? linea.liquidacionId}: sus vales esperan al banco.`,
      );
    });
  }

  private async hacer(accion: () => Promise<void>): Promise<void> {
    this.trabajando.set(true);
    try {
      await accion();
      this.error.set(null);
      this.bloqueFallido.set(false);
      await this.cargar();
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.trabajando.set(false);
    }
  }

  private async cargar(): Promise<void> {
    try {
      const vista = await firstValueFrom(this.api.vista(this.corte()));
      // La primera vez abre en las que esperan confirmación, si hay alguna (AP-372)
      if (this.primeraCarga && vista.resumen.propuestas > 0) {
        this.filtro.set('POR_CONFIRMAR');
      }
      this.primeraCarga = false;
      this.vista.set(vista);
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
