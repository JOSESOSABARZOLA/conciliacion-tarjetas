import { Alerta } from '../../shared/alerta/alerta';
import { afterNextRender, Component, computed, ElementRef, inject, Injector, input, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { GrupoDeLista, TarjetasDeGrupo } from '../../shared/tarjetas-de-grupo/tarjetas-de-grupo';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { Icono } from '../../shared/icono/icono';
import { MatDialog } from '@angular/material/dialog';
import { ActivatedRoute, Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import {
  CruceConfirmado,
  CrucePropuesto,
  CuentaPorCobrarDelRastro,
  FiltroDeCruces,
  Pagina,
  ResultadoDeConfirmarCruces,
} from '../../core/api/contrato';
import { CrucesPropuestosApi } from '../../core/api/cruces-propuestos-api';
import { Avisos } from '../../core/avisos/avisos';
import { conDiagnostico } from '../../core/http/con-diagnostico';
import { diagnosticoDe } from '../../core/http/problema';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { Cargando } from '../../shared/cargando/cargando';
import { confirmar, DatoDelResumen } from '../../shared/confirmacion/confirmacion';
import { BarraDeSeleccion } from '../../shared/barra-de-seleccion/barra-de-seleccion';
import { Comparador, FilaDeComparacion } from '../../shared/comparador/comparador';
import { justificar } from '../../shared/dialogo-con-justificacion/dialogo-con-justificacion';
import { escribirLista, EsquemaDeLista, leerLista } from '../../shared/estado-de-lista/estado-de-lista';
import { FilaNoHecha, ResultadoDeLote } from '../../shared/resultado-de-lote/resultado-de-lote';
import { CorteActual, corteCerrado } from '../corte/corte-actual';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { datosEnPalabras } from '../../shared/formato/datos-del-cruce';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { formatearFecha, formatearFechaHora, formatearImporte } from '../../shared/formato/formatos';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { DatosDeLaEleccion, ElegirCandidata } from './elegir-candidata';
import { Paginacion, TAMANOS_DE_PAGINA } from '../../shared/paginacion/paginacion';
import { abrirDialogo } from '../../shared/dialogo/abrir-dialogo';


/** Cómo se dice en pantalla cada dato que puede no coincidir. */
const DATOS: Record<string, string> = { autorizacion: 'otra autorización', fecha: 'otra fecha' };

/** Cuántas otras cuentas por cobrar del lote y el voucher da como mucho el backend por cruce (AP-312). */
const MAXIMO_DE_OTRAS = 10;

/** Si se puede confirmar junto con otros: propuesto y sin otra cuenta por cobrar que revisar (AP-266). */
function seConfirmaEnLote(cruce: CrucePropuesto): boolean {
  return cruce.estado === 'PROPUESTO' && cruce.candidatasAlternas === 0 && !cruce.porImporte;
}

const UN_DIA = 24 * 60 * 60 * 1000;

/** Cuánto se separa la fecha del ERP de la del vale (AP-402). Las dos son fechas sin hora. */
function queFecha(cruce: CrucePropuesto): string {
  const delErp = cruce.cuentaPorCobrar.fecha;
  if (!delErp) {
    return 'en el ERP no tiene fecha';
  }
  const dias = Math.round((Date.parse(delErp) - Date.parse(cruce.vale.fecha)) / UN_DIA);
  const cuantos = Math.abs(dias);
  return `la fecha en el ERP es ${cuantos} ${cuantos === 1 ? 'día' : 'días'} ${dias > 0 ? 'posterior' : 'anterior'} a la del vale`;
}

/** El voucher con que se nombra el cruce en los avisos. */
function nombreDelVoucher(cruce: CrucePropuesto): string | number {
  return cruce.vale.voucher ?? cruce.vale.transaccionId;
}

/** «por quién y cuándo»: lo que devuelve el backend al confirmar (OPA-032). */
function quienYCuando(confirmado: CruceConfirmado): string {
  return `por ${confirmado.confirmadoPor} el ${formatearFechaHora(confirmado.confirmadoAt)}`;
}

/**
 * SCR-009: los cruces entre un vale y una cuenta por cobrar que el motor propone y una persona confirma, rechaza o
 * cambia por otra candidata (HU-020; AP-264). Nada se concilia sin esa decisión, y los datos recibidos no se modifican
 * (AP-262).
 */
/** El estado y la página en la dirección (UXD-24); lo que no se reconoce se ignora (DEC-014). */
const LISTA_EN_LA_DIRECCION = {
  estado: { tipo: 'opcion', parametro: 'estado', opciones: ['PROPUESTO', 'OBSERVADO', 'CONFIRMADO', 'RECHAZADO'] },
  tamano: { tipo: 'numero', parametro: 'size', opciones: TAMANOS_DE_PAGINA },
  pagina: { tipo: 'pagina', parametro: 'page' },
} as const satisfies EsquemaDeLista;

@Component({
  selector: 'conc-cruces-propuestos',
  imports: [
    Alerta,
    BarraDeSeleccion,
    Comparador,
    ResultadoDeLote,
    Paginacion,
    TarjetasDeGrupo,
    Encabezado,
    Icono,
    TarjetaDeDiagnostico,
    Cargando,
    EstadoVacio,
    EtiquetaDeEstado,
    FechaPipe,
    ImportePipe,
    MatButtonModule,
    MatCheckboxModule,
  ],
  templateUrl: './cruces-propuestos.html',
  styles: `
    @use 'puntos-de-corte' as pc;

    .contador {
      margin: 0;
      padding: var(--conc-espacio-1) var(--conc-espacio-2);
      border-radius: var(--conc-radio-pildora);
      background: var(--conc-advertencia-contenedor);
      color: var(--conc-advertencia);
      font-size: var(--conc-tamano-leyenda);
      line-height: var(--conc-interlinea-cuerpo);
      font-weight: var(--conc-peso-semi);
    }
    .explicacion {
      margin: calc(-1 * var(--conc-espacio-2)) 0 var(--conc-espacio-5);
      font: var(--conc-tipo-ayuda);
      color: var(--conc-texto-secundario);
    }
    .explicacion summary {
      display: inline-flex;
      align-items: center;
      gap: var(--conc-espacio-1);
      cursor: pointer;
    }
    .explicacion[open] summary conc-icono {
      transform: rotate(90deg);
    }
    .explicacion p {
      max-width: 75ch;
      margin: var(--conc-espacio-2) 0 0;
    }
    .cuantos {
      margin: 0 0 var(--conc-espacio-2);
    }
    .elegir-todos {
      margin-bottom: var(--conc-espacio-2);
    }
    .cruces {
      display: grid;
      gap: var(--conc-espacio-4);
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .cruce {
      min-width: 0;
      padding: var(--conc-espacio-4) var(--conc-espacio-5);
      background: var(--conc-superficie);
      border: 1px solid var(--conc-borde);
      border-radius: var(--conc-radio-tarjeta);
    }
    .cruce--elegido {
      border-color: var(--conc-marca);
      box-shadow: 0 0 0 1px var(--conc-marca);
    }
    .cabecera {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--conc-espacio-2) var(--conc-espacio-3);
    }
    .cabecera h2 {
      margin: 0;
      font-size: var(--conc-tamano-subtitulo);
      line-height: var(--conc-interlinea-subtitulo);
      font-weight: var(--conc-peso-semi);
    }
    .regla-del-cruce {
      margin: var(--conc-espacio-3) 0 0;
      font: var(--conc-tipo-ayuda);
      color: var(--conc-texto-secundario);
    }
    .distinto {
      display: flex;
      align-items: flex-start;
      gap: var(--conc-espacio-2);
      margin: var(--conc-espacio-2) 0 0;
      font-variant-numeric: tabular-nums;
      overflow-wrap: anywhere;
    }
    .distinto conc-icono {
      flex: none;
      margin-top: 1px;
      color: var(--conc-advertencia);
    }
    .valor-distinto {
      font-weight: var(--conc-peso-semi);
      color: var(--conc-peligro);
    }
    .por-que {
      margin: 0 0 var(--conc-espacio-2);
    }
    .desplegar {
      height: auto;
      min-height: 40px;
      margin: 0 0 var(--conc-espacio-2);
      padding-block: var(--conc-espacio-2);
      justify-content: flex-start;
      text-align: start;
    }
    .desplegar conc-icono {
      transition: transform var(--conc-duracion-corta, 150ms);
    }
    .desplegar[aria-expanded='true'] conc-icono {
      transform: rotate(90deg);
    }
    .motivo {
      font: var(--conc-tipo-ayuda);
      color: var(--conc-texto-secundario);
    }
    .lote-del-cruce {
      font-size: var(--conc-tamano-ayuda);
      color: var(--conc-texto-secundario);
    }
    .difiere {
      font-weight: var(--conc-peso-fuerte);
      color: var(--conc-peligro);
      background: var(--conc-peligro-suave);
    }
    conc-resultado-de-lote {
      display: block;
      margin-bottom: var(--conc-espacio-4);
    }
    .error-del-cruce {
      margin-top: var(--conc-espacio-3);
    }
    .importe-del-titulo {
      font-variant-numeric: tabular-nums;
    }
    .otras {
      margin-top: var(--conc-espacio-4);
    }
    .otras h3 {
      margin: 0 0 var(--conc-espacio-2);
      font-size: var(--conc-tamano-cuerpo);
      line-height: var(--conc-interlinea-cuerpo);
      font-weight: var(--conc-peso-semi);
    }
    .otras p {
      margin: var(--conc-espacio-2) 0 0;
    }
    .no-coincide {
      font-weight: var(--conc-peso-semi);
    }
    .pie {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: var(--conc-espacio-2) var(--conc-espacio-4);
      margin-top: var(--conc-espacio-3);
    }
    .pie .acciones {
      margin-left: auto;
    }
  `,
})
export class CrucesPropuestos implements OnInit {
  private readonly api = inject(CrucesPropuestosApi);
  private readonly avisos = inject(Avisos);
  private readonly sesion = inject(Sesion);
  private readonly dialogo = inject(MatDialog);
  private readonly ruta = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly inyector = inject(Injector);
  private readonly elemento = inject<ElementRef<HTMLElement>>(ElementRef);
  /** El corte compartido del espacio del corte: tras decidir, sus contadores se actualizan (NAV-2). */
  private readonly corteActual = inject(CorteActual, { optional: true });
  private readonly enLaDireccion = leerLista(this.ruta.snapshot.queryParamMap, LISTA_EN_LA_DIRECCION);
  /** Las filas por página, en la dirección (N10). */
  protected readonly tamanos = TAMANOS_DE_PAGINA;
  private readonly tamano = signal(this.enLaDireccion.tamano);

  /** El corte de la ruta {@code cortes/:corteId/cruces-propuestos}. */
  readonly corteId = input.required<string>();

  protected readonly estados: { valor: FiltroDeCruces; nombre: string }[] = [
    { valor: 'PROPUESTO', nombre: 'Por confirmar' },
    { valor: 'OBSERVADO', nombre: 'Conciliados con observación' },
    { valor: 'CONFIRMADO', nombre: 'Confirmados' },
    { valor: 'RECHAZADO', nombre: 'Rechazados' },
  ];

  protected readonly corte = computed(() => Number(this.corteId()));
  /**
   * Los estados en tarjetas de grupo (UXC-27), cada uno con el total que da el servidor (`totalElements`); sin cifra
   * mientras no llega o si no se pudo pedir. «Por confirmar» pide acción cuando tiene alguno.
   */
  protected readonly grupos = computed<GrupoDeLista[]>(() =>
    this.estados.map((opcion) => {
      const cantidad = this.conteos()[opcion.valor] ?? null;
      return {
        valor: opcion.valor,
        etiqueta: opcion.nombre,
        cantidad,
        pideAccion: opcion.valor === 'PROPUESTO' && (cantidad ?? 0) > 0,
      };
    }),
  );
  protected readonly estado = signal<FiltroDeCruces>(this.enLaDireccion.estado as FiltroDeCruces);
  protected readonly pagina = signal<Pagina<CrucePropuesto> | null>(null);
  /** El total de cada estado según el servidor. */
  private readonly conteos = signal<Partial<Record<FiltroDeCruces, number>>>({});
  /** Los propuestos del corte, sea cual sea la vista: el contador «N por revisar» del encabezado. */
  protected readonly porRevisar = computed(() => this.conteos().PROPUESTO ?? null);
  protected readonly seleccion = signal<ReadonlySet<number>>(new Set());
  protected readonly error = signal<Diagnostico | null>(null);
  /** El resultado de confirmar en lote, cruce por cruce (UXC-29). */
  protected readonly lote = signal<{ hechas: number; elegidas: number; noHechas: FilaNoHecha[] } | null>(null);
  /** Los cruces desplegados: cerrados muestran el vale y en qué no coincide; abiertos, la comparación (UXS-09). */
  protected readonly desplegados = signal<ReadonlySet<number>>(new Set());
  /** El error de una acción sobre un cruce, junto a él. */
  protected readonly errorDelCruce = signal<{ matchId: number; diagnostico: Diagnostico } | null>(null);
  /** Con el corte cerrado solo se consulta (F46 del cierre). */
  protected readonly cerrado = corteCerrado();
  private readonly operaPorRol = this.sesion.tieneRol(OPERAN);
  protected readonly puedeOperar = computed(() => this.operaPorRol && !this.cerrado());
  protected readonly trabajando = signal(false);

  /**
   * Los que se pueden confirmar de una vez: propuestos y sin otra cuenta por cobrar que revisar. Los propuestos por el
   * importe tienen otra, de otro importe: se confirman uno a uno (AP-266).
   */
  protected readonly sinOtraCandidata = computed(() => (this.pagina()?.content ?? []).filter(seConfirmaEnLote));
  protected readonly todosElegidos = computed(
    () => this.sinOtraCandidata().length > 0 && this.sinOtraCandidata().every((cruce) => this.seleccion().has(cruce.matchId)),
  );
  protected readonly seConfirmaEnLote = seConfirmaEnLote;

  /** Por qué un cruce no se elige para confirmar junto con otros (UXV-16). */
  protected motivoParaNoElegir(cruce: CrucePropuesto): string {
    if (cruce.estado !== 'PROPUESTO') {
      return 'Ya no está propuesto.';
    }
    if (cruce.candidatasAlternas > 0) {
      return 'Tiene otras candidatas: se confirma de uno en uno.';
    }
    return 'Cruzó solo por importe: se confirma de uno en uno.';
  }

  /** Lo que concilió el motor no se dice «Confirmado por una persona» (AP-542). */
  protected codigoDelEstado(cruce: CrucePropuesto): string {
    return cruce.observacion ? 'CONFIRMADO_POR_EL_MOTOR' : cruce.estado;
  }
  protected readonly maximoDeOtras = MAXIMO_DE_OTRAS;

  async ngOnInit(): Promise<void> {
    await this.verPagina(this.enLaDireccion.pagina, false);
  }

  protected desplegar(cruce: CrucePropuesto): void {
    const nuevos = new Set(this.desplegados());
    if (nuevos.has(cruce.matchId)) {
      nuevos.delete(cruce.matchId);
    } else {
      nuevos.add(cruce.matchId);
    }
    this.desplegados.set(nuevos);
  }

  /** Los datos que no coinciden según el servidor, con sus dos valores: lo que se ve con el cruce cerrado (UXI-24). */
  protected queDifiere(cruce: CrucePropuesto): FilaDeComparacion[] {
    return this.comparacion(cruce).filter((fila) => fila.coincide === false);
  }

  /** Por qué el cruce espera a una persona: la otra cuenta por cobrar de otro importe, la fecha o lo que no coincide. */
  protected porQue(cruce: CrucePropuesto): string {
    if (cruce.porImporte) {
      return 'En el ERP hay otra cuenta por cobrar con el mismo lote, número de vale y autorización, pero con otro importe; se propone la única con el importe del vale';
    }
    if (cruce.noCoinciden.length === 1 && cruce.noCoinciden[0] === 'fecha') {
      return 'Coinciden el lote, el número de vale, la autorización y el valor, pero ' + queFecha(cruce);
    }
    if (cruce.noCoinciden.length > 0) {
      const tiene = 'En el ERP tiene ' + cruce.noCoinciden.map((dato) => DATOS[dato] ?? dato).join(' y ');
      return cruce.otrasDelLoteYVoucher.length > 0 ? tiene + ', y hay otra cuenta por cobrar con el mismo lote y número de vale' : tiene;
    }
    return 'El vale no trae autorización';
  }

  /** Lo que no coincide de otra cuenta por cobrar con el vale, en palabras, como en el rastro de un error. */
  protected queNoCoincide(otra: CuentaPorCobrarDelRastro): string {
    return otra.noCoinciden.length === 0 ? 'Nada' : datosEnPalabras(otra.noCoinciden);
  }

  protected otraDifiere(otra: CuentaPorCobrarDelRastro, dato: string): boolean {
    return otra.noCoinciden.includes(dato);
  }

  /** El estado siempre filtra: volver a pulsar la tarjeta elegida no la quita (no hay vista «todos»). */
  protected async elegirEstado(valor: string | null): Promise<void> {
    const opcion = this.estados.find((candidata) => candidata.valor === valor);
    if (opcion && opcion.valor !== this.estado()) {
      await this.verEstado(opcion.valor);
    }
  }

  protected async verEstado(estado: FiltroDeCruces): Promise<void> {
    this.estado.set(estado);
    this.lote.set(null);
    await this.verPagina(0);
  }

  /** Si lo que el vale y la cuenta por cobrar tienen en ese dato no coincide. */
  protected noCoincide(cruce: CrucePropuesto, dato: string): boolean {
    return cruce.noCoinciden.includes(dato);
  }

  /**
   * Los datos que compara el servidor (lote, voucher, valor, fecha y autorización), con lo que tiene cada lado y si
   * coinciden según `noCoinciden`: el panel no compara nada (AP-313). El comparador pone primero lo que no coincide
   * (UXC-26). La cuenta por cobrar va como está en el ERP.
   */
  protected comparacion(cruce: CrucePropuesto): FilaDeComparacion[] {
    const { vale, cuentaPorCobrar: erp } = cruce;
    const fila = (dato: string, nombre: string, deVale: string, deErp: string): FilaDeComparacion => ({
      dato: nombre,
      a: deVale,
      b: deErp,
      coincide: !this.noCoincide(cruce, dato),
    });
    return [
      { dato: 'Liquidación · asiento', a: vale.liquidacion, b: erp.asiento, coincide: null, nota: 'No se compara' },
      fila('lote', 'Lote', vale.lote ?? '—', erp.lote ?? '—'),
      fila('voucher', 'Número de vale', vale.voucher ?? '—', erp.voucher ?? '—'),
      fila('valor', 'Valor', formatearImporte(vale.valor), formatearImporte(erp.valor)),
      fila('fecha', 'Fecha', formatearFecha(vale.fecha), erp.fecha ? formatearFecha(erp.fecha) : '—'),
      fila('autorizacion', 'Autorización', vale.autorizacion ?? '—', erp.autorizacion ?? '—'),
    ];
  }

  protected cambiarTamano(tamano: number): void {
    this.tamano.set(tamano);
    void this.verPagina(0);
  }

  protected async verPagina(numero: number, escribir = true): Promise<void> {
    this.seleccion.set(new Set());
    if (escribir) {
      void this.router.navigate([], {
        relativeTo: this.ruta,
        queryParams: escribirLista({ estado: this.estado(), tamano: this.tamano(), pagina: numero }, LISTA_EN_LA_DIRECCION),
        queryParamsHandling: 'merge',
      });
    }
    try {
      const pagina = await firstValueFrom(this.api.delCorte(this.corte(), this.estado(), numero, this.tamano()));
      this.pagina.set(pagina);
      this.conteos.update((conteos) => ({ ...conteos, [this.estado()]: pagina.totalElements }));
      // Las cifras de los otros estados no detienen la lista
      void this.contarLosDemas();
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  protected elegir(cruce: CrucePropuesto, elegido: boolean): void {
    const nueva = new Set(this.seleccion());
    if (elegido) {
      nueva.add(cruce.matchId);
    } else {
      nueva.delete(cruce.matchId);
    }
    this.seleccion.set(nueva);
  }

  protected elegirTodos(elegidos: boolean): void {
    this.seleccion.set(elegidos ? new Set(this.sinOtraCandidata().map((cruce) => cruce.matchId)) : new Set());
  }

  /** El total de los otros estados se pide aparte: basta el `totalElements` de una página de uno. */
  private async contarLosDemas(): Promise<void> {
    const actual = this.estado();
    const totales = await Promise.all(
      this.estados
        .filter((opcion) => opcion.valor !== actual)
        .map(async ({ valor }) => {
          try {
            return [valor, (await firstValueFrom(this.api.delCorte(this.corte(), valor, 0, 1))).totalElements] as const;
          } catch {
            return [valor, undefined] as const;
          }
        }),
    );
    this.conteos.update((conteos) => {
      const nuevos = { ...conteos };
      for (const [valor, total] of totales) {
        if (total === undefined) {
          delete nuevos[valor];
        } else {
          nuevos[valor] = total;
        }
      }
      return nuevos;
    });
  }

  protected async confirmar(cruce: CrucePropuesto): Promise<void> {
    await this.hacer(cruce, async () => {
      const confirmado = await firstValueFrom(this.api.confirmar(cruce.matchId));
      this.avisos.exito(`Cruce del vale ${nombreDelVoucher(cruce)} confirmado ${quienYCuando(confirmado)}.`);
    });
  }

  /** La ventana se abre enseguida y pide las candidatas ella misma (F7, AP-476): su carga y su error van dentro. */
  protected async elegirOtra(cruce: CrucePropuesto): Promise<void> {
    let confirmado: CruceConfirmado | null = null;
    await abrirDialogo<ElegirCandidata, DatosDeLaEleccion, number>(this.dialogo, ElegirCandidata, 'grande', {
      cruce,
      candidatas: () => this.api.candidatas(cruce.matchId),
      cruzar: async (elegida) => {
        confirmado = await conDiagnostico(this.api.confirmar(cruce.matchId, elegida));
      },
    });
    if (confirmado === null) {
      return;
    }
    const hecho: CruceConfirmado = confirmado;
    await this.hacer(cruce, async () =>
      this.avisos.exito(`Vale ${nombreDelVoucher(cruce)} cruzado con la cuenta por cobrar elegida ${quienYCuando(hecho)}.`),
    );
  }

  /** Rechazar con el diálogo común con justificación y los textos de siempre (UXC-10; DLG-07). */
  protected async rechazar(cruce: CrucePropuesto): Promise<void> {
    const indice = this.indiceDe(cruce);
    const motivo = await justificar(this.dialogo, {
      titulo: cruce.vale.voucher ? `Rechazar el cruce del vale ${cruce.vale.voucher}` : 'Rechazar el cruce propuesto',
      sobretitulo: `Vale ${cruce.vale.voucher ?? '—'} · ${formatearImporte(cruce.vale.valor)}`,
      consecuencia:
        'El vale vuelve a la bandeja de errores y este par no se vuelve a proponer. Queda quién lo rechazó y por qué.',
      objeto: this.resumen(cruce).map((dato) => `${dato.etiqueta}: ${dato.valor}`),
      accion: 'Rechazar',
      destructiva: true,
      etiqueta: 'Por qué no es su cuenta por cobrar',
      guardar: async (texto) => {
        try {
          await firstValueFrom(this.api.rechazar(cruce.matchId, texto));
        } catch (error) {
          throw diagnosticoDe(error);
        }
      },
    });
    if (motivo === null) {
      return;
    }
    this.avisos.exito(`Cruce del vale ${nombreDelVoucher(cruce)} rechazado.`);
    this.error.set(null);
    this.errorDelCruce.set(null);
    await this.verPagina(this.pagina()?.page ?? 0, false);
    void this.corteActual?.recargar().catch(() => undefined);
    this.enfocarDespues(cruce.matchId, indice);
  }

  protected async confirmarSeleccionados(): Promise<void> {
    const cruces = this.sinOtraCandidata().filter((cruce) => this.seleccion().has(cruce.matchId));
    if (cruces.length === 0) {
      return;
    }
    let resultado: ResultadoDeConfirmarCruces | null = null;
    await confirmar(this.dialogo, {
      titulo: `Confirmar ${cruces.length} ${cruces.length === 1 ? 'cruce' : 'cruces'}`,
      consecuencia:
        'Cada vale queda conciliado con su cuenta por cobrar y entra en el archivo para el ERP. Queda quién los confirmó.',
      accion: 'Confirmar',
      enCurso: 'Confirmando…',
      guardar: async () => {
        resultado = await conDiagnostico(this.api.confirmarVarios(cruces.map((cruce) => cruce.matchId)));
      },
    });
    if (resultado === null) {
      return;
    }
    const { confirmados, rechazados }: ResultadoDeConfirmarCruces = resultado;
    const nombre = (matchId: number): string => {
      const cruce = cruces.find((candidato) => candidato.matchId === matchId);
      return cruce ? `Vale ${nombreDelVoucher(cruce)}` : `Cruce ${matchId}`;
    };
    // El resultado del lote, cruce por cruce (UXC-29)
    await this.hacer(null, async () =>
      this.lote.set({
        hechas: confirmados.length,
        elegidas: cruces.length,
        noHechas: rechazados.map(({ matchId, porQue }) => ({ objeto: nombre(matchId), motivo: porQue })),
      }),
    );
  }

  /** DLG-07: el par que se rechaza, con los dos lados tal como llegan del backend. */
  private resumen(cruce: CrucePropuesto): DatoDelResumen[] {
    const { vale, cuentaPorCobrar } = cruce;
    return [
      { etiqueta: 'Número de vale', valor: `${vale.voucher ?? '—'}, lote ${vale.lote ?? '—'}` },
      { etiqueta: 'Liquidación', valor: vale.liquidacion ?? '—' },
      {
        etiqueta: 'Vale',
        valor: `${formatearFecha(vale.fecha)}, ${formatearImporte(vale.valor)}, autorización ${vale.autorizacion ?? '—'}`,
      },
      {
        etiqueta: 'Cuenta por cobrar en el ERP',
        valor:
          `asiento ${cuentaPorCobrar.asiento ?? '—'}, ${formatearFecha(cuentaPorCobrar.fecha)}, ` +
          `${formatearImporte(cuentaPorCobrar.valor)}, autorización ${cuentaPorCobrar.autorizacion ?? '—'}`,
      },
      { etiqueta: 'Regla del pack', valor: cruce.regla },
      { etiqueta: 'Por qué espera a una persona', valor: this.porQue(cruce) },
    ];
  }

  /**
   * Una acción: mientras dura, los botones conservan el foco (UXK-12). Si es sobre un cruce, su error se explica junto
   * a él y, al terminar, el foco pasa al cruce que ocupa su lugar; los contadores del corte se actualizan.
   */
  private async hacer(cruce: CrucePropuesto | null, accion: () => Promise<void>): Promise<void> {
    const indice = cruce ? this.indiceDe(cruce) : -1;
    this.trabajando.set(true);
    this.errorDelCruce.set(null);
    try {
      await accion();
      this.error.set(null);
      await this.verPagina(this.pagina()?.page ?? 0, false);
      void this.corteActual?.recargar().catch(() => undefined);
      if (cruce) {
        this.enfocarDespues(cruce.matchId, indice);
      }
    } catch (error) {
      if (cruce) {
        this.errorDelCruce.set({ matchId: cruce.matchId, diagnostico: diagnosticoDe(error) });
      } else {
        this.error.set(diagnosticoDe(error));
      }
    } finally {
      this.trabajando.set(false);
    }
  }

  private indiceDe(cruce: CrucePropuesto): number {
    return (this.pagina()?.content ?? []).findIndex((candidato) => candidato.matchId === cruce.matchId);
  }

  /** Tras decidir un cruce, el foco pasa al que ocupa su lugar; si no queda ninguno, al título (UXA-03; UXK-12). */
  private enfocarDespues(matchId: number, indice: number): void {
    afterNextRender(
      () => {
        const raiz = this.elemento.nativeElement;
        const cruces = Array.from(raiz.querySelectorAll<HTMLElement>('li[data-cruce]'));
        const mismo = cruces.find((cruce) => cruce.dataset['cruce'] === String(matchId));
        const destino = mismo ?? cruces[Math.min(Math.max(indice, 0), cruces.length - 1)];
        const enfocable = destino?.querySelector<HTMLElement>('button.desplegar');
        if (enfocable) {
          enfocable.focus();
        } else {
          raiz.querySelector<HTMLElement>('h1')?.focus();
        }
      },
      { injector: this.inyector },
    );
  }
}
