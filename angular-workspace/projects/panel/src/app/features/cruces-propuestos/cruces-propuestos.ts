import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { ChipsDeFiltro, OpcionDeFiltro } from '../../shared/chips-de-filtro/chips-de-filtro';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { Icono } from '../../shared/icono/icono';
import { MatDialog } from '@angular/material/dialog';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import {
  CruceConfirmado,
  CrucePropuesto,
  CuentaPorCobrarDelRastro,
  EstadoDeCrucePropuesto,
  Pagina,
} from '../../core/api/contrato';
import { CrucesPropuestosApi } from '../../core/api/cruces-propuestos-api';
import { Avisos } from '../../core/avisos/avisos';
import { diagnosticoDe } from '../../core/http/problema';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { Cargando } from '../../shared/cargando/cargando';
import { confirmar, DatoDelResumen } from '../../shared/confirmacion/confirmacion';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { datosEnPalabras } from '../../shared/formato/datos-del-cruce';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { formatearFecha, formatearFechaHora, formatearImporte } from '../../shared/formato/formatos';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { DatosDeLaEleccion, ElegirCandidata } from './elegir-candidata';
import { contextoDelCorte, CortesConocidos, tituloConLiquidador } from '../../core/marco/cortes-conocidos';
import { Paginacion } from '../../shared/paginacion/paginacion';
import { ANCHO_DE_DIALOGO } from '../../shared/medidas/medidas';

const TAMANO_DE_PAGINA = 50;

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
/** Un dato de la comparación entre el vale y la cuenta por cobrar, ya en texto. */
interface FilaDeComparacion {
  dato: string;
  nombre: string;
  clase: string;
  vale: string;
  erp: string;
  coincide: boolean;
}

@Component({
  selector: 'conc-cruces-propuestos',
  imports: [
    Paginacion,
    ChipsDeFiltro,
    Encabezado,
    Icono,
    TarjetaDeDiagnostico,
    Cargando,
    EstadoVacio,
    EtiquetaDeEstado,
    FechaPipe,
    ImportePipe,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
  ],
  templateUrl: './cruces-propuestos.html',
  styles: `
    @use 'puntos-de-corte' as pc;

    .contador {
      margin: 0;
      padding: 2px 10px;
      border-radius: var(--conc-radio-pildora);
      background: var(--conc-advertencia-contenedor);
      color: var(--conc-advertencia);
      font-size: 0.75rem;
      line-height: 1.25rem;
      font-weight: 600;
    }
    .regla {
      display: flex;
      align-items: flex-start;
      gap: 8px;
      margin: -8px 0 20px;
      font-size: 0.8125rem;
      line-height: 1.125rem;
      color: var(--conc-texto-secundario);
    }
    .regla conc-icono {
      flex: none;
      margin-top: 1px;
    }
    conc-chips-de-filtro {
      display: block;
      margin-bottom: 16px;
    }
    .cuantos {
      margin: 0 0 8px;
    }
    .elegir-todos {
      margin-bottom: 8px;
    }
    .cruces {
      display: grid;
      gap: 16px;
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .cruce {
      min-width: 0;
      padding: 16px 20px;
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
      gap: 8px 12px;
    }
    h3 {
      margin: 0;
      font-size: 1rem;
      line-height: 1.5rem;
      font-weight: 600;
    }
    .regla-del-cruce {
      margin-left: auto;
      font-size: 0.8125rem;
      color: var(--conc-texto-secundario);
    }
    .por-que {
      display: flex;
      align-items: flex-start;
      gap: 8px;
      margin: 12px 0;
      padding: 8px 12px;
      border-radius: var(--conc-radio-control);
      background: var(--conc-advertencia-contenedor);
      color: var(--conc-advertencia);
    }
    .por-que conc-icono {
      flex: none;
      margin-top: 1px;
    }
    .comparacion {
      margin: 0;
    }
    .comparacion tbody th {
      width: 12rem;
      font-weight: 500;
      color: var(--conc-texto-secundario);
    }
    .inicio-erp {
      border-inline-start: 2px solid var(--conc-borde);
    }
    .difiere {
      font-weight: 700;
      color: var(--conc-peligro);
      background: var(--conc-peligro-suave);
    }
    .comparacion .fila-difiere th {
      font-weight: 600;
      color: var(--conc-peligro);
    }
    .resultado {
      white-space: nowrap;
      font-weight: 600;
      color: var(--conc-exito);
    }
    .resultado conc-icono {
      vertical-align: -3px;
    }
    .resultado.no-coincide {
      color: var(--conc-peligro);
    }
    /* En pantalla estrecha la columna del dato no reserva 12rem y el resultado se ve por su icono; el texto sigue
       para el lector de pantalla. */
    @include pc.hasta(pc.$medio) {
      .comparacion tbody th {
        width: auto;
      }
      .comparacion th,
      .comparacion td {
        padding-inline: 8px;
      }
      .texto-del-resultado {
        position: absolute;
        width: 1px;
        height: 1px;
        overflow: hidden;
        clip-path: inset(50%);
        white-space: nowrap;
      }
    }
    .importe-del-titulo {
      font-variant-numeric: tabular-nums;
    }
    .otras {
      margin-top: 16px;
    }
    .otras h4 {
      margin: 0 0 8px;
      font-size: 0.875rem;
      line-height: 1.25rem;
      font-weight: 600;
    }
    .otras p {
      margin: 8px 0 0;
    }
    .no-coincide {
      font-weight: 600;
    }
    .pie {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 8px 16px;
      margin-top: 12px;
    }
    .pie .acciones {
      margin-left: auto;
    }
    .aviso-de-fallo {
      border-color: var(--conc-peligro);
      background: var(--conc-peligro-suave);
    }
  `,
})
export class CrucesPropuestos implements OnInit {
  private readonly api = inject(CrucesPropuestosApi);
  private readonly avisos = inject(Avisos);
  private readonly sesion = inject(Sesion);
  private readonly dialogo = inject(MatDialog);

  /** El corte de la ruta {@code cortes/:corteId/cruces-propuestos}. */
  readonly corteId = input.required<string>();

  protected readonly estados: { valor: EstadoDeCrucePropuesto; nombre: string }[] = [
    { valor: 'PROPUESTO', nombre: 'Por confirmar' },
    { valor: 'CONFIRMADO', nombre: 'Confirmados' },
    { valor: 'RECHAZADO', nombre: 'Rechazados' },
  ];

  protected readonly corte = computed(() => Number(this.corteId()));
  private readonly cortesConocidos = inject(CortesConocidos);
  /** El título y el contexto con el liquidador y las fechas del corte, como el prototipo (iteración 2, 1.6). */
  protected readonly titulo = computed(() =>
    tituloConLiquidador('Cruces por confirmar', this.cortesConocidos.delCorte(this.corte())),
  );
  protected readonly contexto = computed(() =>
    contextoDelCorte(this.cortesConocidos.delCorte(this.corte()), 'lo que el motor propone y solo se concilia cuando una persona lo confirma'),
  );
  /** Las pestañas de estado: solo «Por confirmar» lleva cifra, la que da el servidor (`totalElements`). */
  protected readonly opcionesDeEstado = computed<OpcionDeFiltro[]>(() =>
    this.estados.map((opcion) => ({
      valor: opcion.valor,
      texto: opcion.nombre,
      conteo: opcion.valor === 'PROPUESTO' ? this.porRevisar() : null,
    })),
  );
  protected readonly estado = signal<EstadoDeCrucePropuesto>('PROPUESTO');
  protected readonly pagina = signal<Pagina<CrucePropuesto> | null>(null);
  /** Los propuestos del corte, sea cual sea la vista: el contador «N por revisar» del encabezado. */
  protected readonly porRevisar = signal<number | null>(null);
  protected readonly seleccion = signal<ReadonlySet<number>>(new Set());
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly noConfirmados = signal<{ matchId: number; porQue: string }[]>([]);
  protected readonly puedeOperar = signal(false);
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
  protected readonly maximoDeOtras = MAXIMO_DE_OTRAS;

  async ngOnInit(): Promise<void> {
    this.puedeOperar.set(this.sesion.tieneRol(OPERAN));
    await this.verPagina(0);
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
      return 'En el ERP tiene ' + cruce.noCoinciden.map((dato) => DATOS[dato] ?? dato).join(' y ');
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

  protected async elegirEstado(valor: string): Promise<void> {
    const opcion = this.estados.find((candidata) => candidata.valor === valor);
    if (opcion) {
      await this.verEstado(opcion.valor);
    }
  }

  protected async verEstado(estado: EstadoDeCrucePropuesto): Promise<void> {
    this.estado.set(estado);
    this.noConfirmados.set([]);
    await this.verPagina(0);
  }

  /** Si lo que el vale y la cuenta por cobrar tienen en ese dato no coincide. */
  protected noCoincide(cruce: CrucePropuesto, dato: string): boolean {
    return cruce.noCoinciden.includes(dato);
  }

  /**
   * Los cinco datos que compara el servidor (lote, voucher, valor, fecha y autorización), con lo que tiene cada lado y
   * si coinciden según `noCoinciden`: el panel no compara nada (AP-313). La cuenta por cobrar va como está en el ERP.
   */
  protected comparacion(cruce: CrucePropuesto): FilaDeComparacion[] {
    const { vale, cuentaPorCobrar: erp } = cruce;
    const fila = (dato: string, nombre: string, clase: string, deVale: string, deErp: string): FilaDeComparacion => ({
      dato,
      nombre,
      clase,
      vale: deVale,
      erp: deErp,
      coincide: !this.noCoincide(cruce, dato),
    });
    return [
      fila('lote', 'Lote', 'mono', vale.lote ?? '—', erp.lote ?? '—'),
      fila('voucher', 'Voucher', 'mono', vale.voucher ?? '—', erp.voucher ?? '—'),
      fila('valor', 'Valor', 'importe', formatearImporte(vale.valor), formatearImporte(erp.valor)),
      fila('fecha', 'Fecha', 'fecha', formatearFecha(vale.fecha), erp.fecha ? formatearFecha(erp.fecha) : '—'),
      fila('autorizacion', 'Autorización', 'mono', vale.autorizacion ?? '—', erp.autorizacion ?? '—'),
    ];
  }

  protected async verPagina(numero: number): Promise<void> {
    this.seleccion.set(new Set());
    try {
      const pagina = await firstValueFrom(this.api.delCorte(this.corte(), this.estado(), numero, TAMANO_DE_PAGINA));
      this.pagina.set(pagina);
      if (this.estado() === 'PROPUESTO') {
        this.porRevisar.set(pagina.totalElements);
      } else {
        await this.contarPorRevisar();
      }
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

  /** Fuera de la vista «Por confirmar», el contador se pide aparte: basta el total de una página de uno. */
  private async contarPorRevisar(): Promise<void> {
    try {
      this.porRevisar.set((await firstValueFrom(this.api.delCorte(this.corte(), 'PROPUESTO', 0, 1))).totalElements);
    } catch {
      this.porRevisar.set(null);
    }
  }

  protected async confirmar(cruce: CrucePropuesto): Promise<void> {
    await this.hacer(async () => {
      const confirmado = await firstValueFrom(this.api.confirmar(cruce.matchId));
      this.avisos.exito(`Cruce del vale ${nombreDelVoucher(cruce)} confirmado ${quienYCuando(confirmado)}.`);
    });
  }

  protected async elegirOtra(cruce: CrucePropuesto): Promise<void> {
    let candidatas;
    try {
      candidatas = (await firstValueFrom(this.api.candidatas(cruce.matchId))).candidatas;
    } catch (error) {
      this.error.set(diagnosticoDe(error));
      return;
    }
    const elegida = await firstValueFrom(
      this.dialogo
        .open<ElegirCandidata, DatosDeLaEleccion, number>(ElegirCandidata, { data: { cruce, candidatas }, width: ANCHO_DE_DIALOGO.grande })
        .afterClosed(),
    );
    if (typeof elegida !== 'number') {
      return;
    }
    await this.hacer(async () => {
      const confirmado = await firstValueFrom(this.api.confirmar(cruce.matchId, elegida));
      this.avisos.exito(
        `Vale ${nombreDelVoucher(cruce)} cruzado con la cuenta por cobrar elegida ${quienYCuando(confirmado)}.`,
      );
    });
  }

  protected async rechazar(cruce: CrucePropuesto): Promise<void> {
    const respuesta = await confirmar(this.dialogo, {
      titulo: 'Rechazar el cruce propuesto',
      consecuencia:
        'El vale vuelve a la bandeja de errores y este par no se vuelve a proponer. Queda quién lo rechazó y por qué.',
      accion: 'Rechazar',
      resumen: this.resumen(cruce),
      motivo: 'Por qué no es su cuenta por cobrar',
    });
    if (!respuesta?.motivo) {
      return;
    }
    const motivo = respuesta.motivo;
    await this.hacer(async () => {
      await firstValueFrom(this.api.rechazar(cruce.matchId, motivo));
      this.avisos.exito(`Cruce del vale ${nombreDelVoucher(cruce)} rechazado.`);
    });
  }

  protected async confirmarSeleccionados(): Promise<void> {
    const cruces = this.sinOtraCandidata().filter((cruce) => this.seleccion().has(cruce.matchId));
    if (cruces.length === 0) {
      return;
    }
    const respuesta = await confirmar(this.dialogo, {
      titulo: `Confirmar ${cruces.length} ${cruces.length === 1 ? 'cruce' : 'cruces'}`,
      consecuencia:
        'Cada vale queda conciliado con su cuenta por cobrar y entra en el archivo para el ERP. Queda quién los confirmó.',
      accion: 'Confirmar',
    });
    if (respuesta === null) {
      return;
    }
    await this.hacer(async () => {
      const resultado = await firstValueFrom(this.api.confirmarVarios(cruces.map((cruce) => cruce.matchId)));
      this.noConfirmados.set(resultado.rechazados.map(({ matchId, porQue }) => ({ matchId, porQue })));
      const confirmados = resultado.confirmados.length;
      this.avisos.exito(`${confirmados} ${confirmados === 1 ? 'cruce confirmado' : 'cruces confirmados'}.`);
    });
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
      { etiqueta: 'Regla', valor: cruce.regla },
      { etiqueta: 'Por qué espera a una persona', valor: this.porQue(cruce) },
    ];
  }

  private async hacer(accion: () => Promise<void>): Promise<void> {
    this.trabajando.set(true);
    try {
      await accion();
      this.error.set(null);
      await this.verPagina(this.pagina()?.page ?? 0);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.trabajando.set(false);
    }
  }
}
