import { EstadoVacio, lineaDeFiltros } from '../../shared/estado-vacio/estado-vacio';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { Cargando } from '../../shared/cargando/cargando';
import { Densidad, DensidadDeTablas } from '../../shared/densidad/densidad';
import { Importe } from '../../shared/importe/importe';
import { NavegacionDePanel, vecinosDe } from '../../shared/navegacion-de-panel/navegacion-de-panel';
import { PanelLateral } from '../../shared/panel-lateral/panel-lateral';
import { Location } from '@angular/common';
import {
  afterNextRender,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  Injector,
  input,
  signal,
  untracked,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { debounceTime, firstValueFrom } from 'rxjs';
import { DetalleDeVoucher, FiltrosDeTransacciones, Pagina, TransaccionDelCorte } from '../../core/api/contrato';
import { CortesApi } from '../../core/api/cortes-api';
import { TransaccionesApi } from '../../core/api/transacciones-api';
import { diagnosticoDe } from '../../core/http/problema';
import { DescargaArchivoService } from '../../core/descargas/descarga-archivo';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { Filtros } from '../../shared/filtros/filtros';
import { Icono } from '../../shared/icono/icono';
import { ESTADOS_DEL_VOUCHER } from './estados-del-voucher';
import { aLaDireccion, EstadoDeLaLista, leerDeLaDireccion, OpcionesDeLaLista } from './lista-en-la-direccion';
import { Paginacion, TAMANOS_DE_PAGINA } from '../../shared/paginacion/paginacion';
import { CabeceraOrdenable } from '../../shared/tablas/cabecera-ordenable';
import { columnasConDatos } from '../../shared/tablas/columnas-con-datos';
import { VistaRapidaDelVale } from '../voucher/vista-rapida-del-vale';

/** Espera tras la última tecla de la búsqueda, para no pedir una página por letra. */
const ESPERA_DE_BUSQUEDA_MS = 300;

/** El voucher que se acaba de ver, si se volvió de su detalle con «Volver al corte» (AP-305). */
function voucherPorEnfocar(estado: unknown): number | null {
  const valor = typeof estado === 'object' && estado !== null ? (estado as Record<string, unknown>)['enfocar'] : null;
  return typeof valor === 'number' && Number.isSafeInteger(valor) && valor > 0 ? valor : null;
}

/**
 * SCR-006, detalle voucher a voucher: paginado en el servidor, con filtros por estado y marca, búsqueda, exportación a
 * Excel con los mismos filtros y el enlace al detalle de cada voucher (SCR-007; AP-302). Filtros, orden, tamaño y página
 * viven en la dirección, para volver a la lista como estaba (AP-305).
 */
@Component({
  selector: 'conc-transacciones-del-corte',
  imports: [
    CabeceraOrdenable,
    Paginacion,
    Filtros,
    TarjetaDeDiagnostico,
    EstadoVacio,
    EtiquetaDeEstado,
    Importe,
    Cargando,
    Densidad,
    PanelLateral,
    NavegacionDePanel,
    VistaRapidaDelVale,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    RouterLink,
    Icono,
  ],
  styles: `
    @use 'puntos-de-corte' as pc;

    /* Desde 720 px se ordena en la cabecera; por debajo hay columnas que no se ven y queda la lista (N08) */
    @include pc.desde(pc.$medio) {
      .orden-en-lista {
        display: none;
      }
    }
    .cabecera {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: var(--conc-espacio-3) var(--conc-espacio-4);
      margin-bottom: var(--conc-espacio-4);
    }
    .herramientas,
    .acciones-del-vale {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--conc-espacio-2);
    }
    .acciones-del-vale {
      justify-content: flex-end;
    }
    .busqueda {
      width: 18rem;
      max-width: 100%;
    }
    .busqueda conc-icono {
      margin: 0 var(--conc-espacio-1) 0 var(--conc-espacio-3);
      color: var(--conc-texto-secundario);
    }
    .filtros {
      align-items: flex-start;
    }
  `,
  templateUrl: './transacciones-del-corte.html',
})
export class TransaccionesDelCorte {
  readonly corteId = input.required<number>();
  readonly marcas = input<string[]>([]);
  /** Cambia cuando termina una corrida: la lista se vuelve a pedir. */
  readonly version = input(0);

  private readonly cortes = inject(CortesApi);
  private readonly transacciones = inject(TransaccionesApi);
  protected readonly densidad = inject(DensidadDeTablas);
  private readonly router = inject(Router);
  private readonly ruta = inject(ActivatedRoute);
  private readonly anfitrion = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);

  /** Los estados como chips (rediseño, plan §7), sin conteo: el backend no lo da por estado (C6). */
  protected readonly estadosDelVoucher = ESTADOS_DEL_VOUCHER;
  /** El chip elegido: el único estado del filtro, o «Todos» sin ninguno. */
  protected readonly estadoElegido = signal('');
  /** Los órdenes que admite la API, en los dos sentidos: los de la cabecera y los de «Ordenar por» en estrecho (N08). */
  protected readonly ordenes = [
    { valor: 'voucher,asc', etiqueta: 'Vale, ascendente' },
    { valor: 'voucher,desc', etiqueta: 'Vale, descendente' },
    { valor: 'lote,asc', etiqueta: 'Lote, ascendente' },
    { valor: 'lote,desc', etiqueta: 'Lote, descendente' },
    { valor: 'liquidacion,asc', etiqueta: 'Liquidación, ascendente' },
    { valor: 'liquidacion,desc', etiqueta: 'Liquidación, descendente' },
    { valor: 'valorBruto,desc', etiqueta: 'Valor, de mayor a menor' },
    { valor: 'valorBruto,asc', etiqueta: 'Valor, de menor a mayor' },
    { valor: 'estado,asc', etiqueta: 'Estado, ascendente' },
    { valor: 'estado,desc', etiqueta: 'Estado, descendente' },
  ];
  protected readonly tamanos = TAMANOS_DE_PAGINA;
  private readonly opciones: OpcionesDeLaLista = {
    estados: ESTADOS_DEL_VOUCHER.map((estado) => estado.codigo),
    ordenes: this.ordenes.map((orden) => orden.valor),
    tamanos: this.tamanos,
  };
  protected readonly filtros = new FormGroup({
    estados: new FormControl<string[]>([], { nonNullable: true }),
    marca: new FormControl<string | null>(null),
    texto: new FormControl('', { nonNullable: true }),
    orden: new FormControl('voucher,asc', { nonNullable: true }),
    tamano: new FormControl(50, { nonNullable: true }),
  });
  protected readonly pagina = signal<Pagina<TransaccionDelCorte> | null>(null);
  /** «Marca» y «Documento del ERP» solo si algún voucher de la página los tiene (plan de la iteración 2, 1.11). */
  protected readonly columnas = computed(() =>
    columnasConDatos(this.pagina()?.content ?? [], {
      marca: (voucher) => voucher.marca,
      documento: (voucher) => voucher.numeroDiarioAx,
    }),
  );
  protected readonly error = signal<Diagnostico | null>(null);
  private readonly elegidos = signal<FiltrosDeTransacciones>({ estados: [], marca: null, texto: null });
  protected readonly exportacion = computed(() => this.cortes.rutaDeLaExportacion(this.corteId(), this.elegidos()));
  private readonly descargas = inject(DescargaArchivoService);
  /** La exportación pasa por la API con su error explicado, como las demás descargas (UXQ-06; UXA-21; UXV-18). */
  protected readonly exportando = signal(false);
  protected readonly errorDeExportacion = signal<Diagnostico | null>(null);
  /** La dirección de la lista tal como está, que «Abrir el detalle completo» guarda para «Volver al corte» (AP-305). */
  protected readonly direccion = signal(this.router.url);
  /** El vale de la vista rápida, junto a la lista (UXM-23), y lo que da el servidor de él. */
  protected readonly valeAbierto = signal<TransaccionDelCorte | null>(null);
  /** El vale anterior y el siguiente al abierto, en la página visible (M08). */
  protected readonly vecinos = computed(() =>
    vecinosDe(this.pagina()?.content ?? [], (vale) => vale.transaccionId === this.valeAbierto()?.transaccionId),
  );
  /** El vale que pide la dirección al llegar: se abre si está en la página. */
  private porAbrir = Number(this.ruta.snapshot.queryParamMap.get('vale'));
  protected readonly detalleDelVale = signal<DetalleDeVoucher | null>(null);
  protected readonly errorDelVale = signal<Diagnostico | null>(null);
  private porEnfocar = voucherPorEnfocar(inject(Location).getState());
  private corteMostrado: number | null = null;

  constructor() {
    this.filtros.valueChanges.pipe(debounceTime(ESPERA_DE_BUSQUEDA_MS)).subscribe(() => void this.verPagina(0));
    effect(() => {
      const corte = this.corteId();
      this.version();
      untracked(() => {
        if (corte === this.corteMostrado) {
          // Terminó una corrida: los estados cambiaron, así que se vuelve a la primera página con los mismos filtros
          void this.verPagina(0);
          return;
        }
        this.corteMostrado = corte;
        const { pagina, ...filtros } = leerDeLaDireccion(this.ruta.snapshot.queryParamMap, this.opciones);
        this.filtros.setValue(filtros, { emitEvent: false });
        void this.verPagina(pagina);
      });
    });
  }

  protected async verPagina(numero: number): Promise<void> {
    const valores = this.filtros.getRawValue();
    const texto = valores.texto.trim();
    const filtros: FiltrosDeTransacciones = {
      estados: valores.estados,
      marca: valores.marca,
      texto: texto === '' ? null : texto,
    };
    this.elegidos.set(filtros);
    this.estadoElegido.set(valores.estados.join(','));
    try {
      const pagina = await firstValueFrom(
        this.cortes.transacciones(this.corteId(), filtros, numero, valores.tamano, valores.orden),
      );
      if (pagina.content.length === 0 && numero > 0 && pagina.totalPages > 0) {
        // La página de la dirección ya no existe: se muestra la última que hay
        await this.verPagina(pagina.totalPages - 1);
        return;
      }
      this.pagina.set(pagina);
      this.error.set(null);
      // La vista rápida es de un vale de la lista: si ya no está en ella, se cierra
      const abierto = this.valeAbierto()?.transaccionId;
      if (abierto !== undefined && !pagina.content.some((vale) => vale.transaccionId === abierto)) {
        this.valeAbierto.set(null);
      }
      this.enfocarElVoucherVisto();
      const pedido = pagina.content.find((vale) => vale.transaccionId === this.porAbrir);
      this.porAbrir = 0;
      if (pedido) {
        void this.verVale(pedido);
      }
      await this.guardarEnLaDireccion({ ...valores, pagina: numero });
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  /** Desde la lista o la navegación del panel: con su sitio en la dirección (M08). */
  protected abrirVale(vale: TransaccionDelCorte): void {
    void this.verVale(vale);
    this.escribirElVale(vale.transaccionId);
  }

  private async verVale(vale: TransaccionDelCorte): Promise<void> {
    this.valeAbierto.set(vale);
    this.detalleDelVale.set(null);
    this.errorDelVale.set(null);
    // Si mientras tanto se abrió otro o se cerró, su respuesta ya no se muestra
    const vigente = () => this.valeAbierto()?.transaccionId === vale.transaccionId;
    try {
      const detalle = await firstValueFrom(this.transacciones.detalle(vale.transaccionId));
      if (vigente()) {
        this.detalleDelVale.set(detalle);
      }
    } catch (error) {
      if (vigente()) {
        this.errorDelVale.set(diagnosticoDe(error));
      }
    }
  }

  protected reintentarVale(): void {
    const vale = this.valeAbierto();
    if (vale) {
      void this.verVale(vale);
    }
  }

  protected cerrarVale(): void {
    this.valeAbierto.set(null);
    this.escribirElVale(null);
  }

  /** El vale abierto, en la dirección y sin una entrada nueva en el historial. */
  private escribirElVale(vale: number | null): void {
    void this.router.navigate([], { relativeTo: this.ruta, queryParams: { vale }, queryParamsHandling: 'merge', replaceUrl: true });
  }

  /** Los filtros aplicados de verdad (lo que se pidió al servidor), con su texto para el chip (F7). */
  protected readonly aplicados = computed(() => {
    const { estados, marca, texto } = this.elegidos();
    const aplicados: { clave: 'estado' | 'texto' | 'marca'; texto: string }[] = estados.map((codigo) => ({
      clave: 'estado' as const,
      texto: `Estado: ${ESTADOS_DEL_VOUCHER.find((estado) => estado.codigo === codigo)?.nombre ?? codigo}`,
    }));
    if (texto) {
      aplicados.push({ clave: 'texto', texto: `Búsqueda: «${texto}»` });
    }
    if (marca) {
      aplicados.push({ clave: 'marca', texto: `Marca: ${marca}` });
    }
    return aplicados;
  });
  protected readonly textosAplicados = computed(() => this.aplicados().map((aplicado) => aplicado.texto));

  /** «Limpiar filtros» quita los filtros y deja el orden y las filas por página que eligió la persona. */
  protected limpiar(): void {
    this.filtros.patchValue({ estados: [], marca: null, texto: '' });
  }

  protected quitar(indice: number): void {
    const aplicado = this.aplicados()[indice];
    if (aplicado?.clave === 'estado') {
      this.elegirEstado('');
    } else if (aplicado?.clave === 'texto') {
      this.filtros.controls.texto.setValue('');
    } else if (aplicado?.clave === 'marca') {
      this.filtros.controls.marca.setValue(null);
    }
  }

  /** Los filtros activos en una línea, para el vacío «sin resultados»; sin filtros, nulo (plan de la iteración 2, 1.2). */
  protected textoDeLosFiltros(): string | null {
    const { estados, marca, texto } = this.elegidos();
    const filtros = estados.map(
      (codigo) => `estado «${ESTADOS_DEL_VOUCHER.find((estado) => estado.codigo === codigo)?.nombre ?? codigo}»`,
    );
    if (texto) {
      filtros.push(`búsqueda «${texto}»`);
    }
    if (marca) {
      filtros.push(`marca «${marca}»`);
    }
    return lineaDeFiltros(filtros);
  }

  protected elegirEstado(codigo: string): void {
    this.estadoElegido.set(codigo);
    this.filtros.controls.estados.setValue(codigo === '' ? [] : [codigo]);
  }

  /** Reemplaza la entrada del historial: Atrás lleva a la pantalla anterior, no a la página anterior de la lista. */
  private async guardarEnLaDireccion(estado: EstadoDeLaLista): Promise<void> {
    await this.router.navigate([], {
      relativeTo: this.ruta,
      queryParams: { ...aLaDireccion(estado, this.opciones), vale: this.valeAbierto()?.transaccionId ?? null },
      replaceUrl: true,
    });
    // Sin el vale abierto: al volver del detalle, el foco va a su número en la lista (AP-305)
    const lista = this.router.parseUrl(this.router.url);
    delete lista.queryParams['vale'];
    this.direccion.set(this.router.serializeUrl(lista));
  }

  /** Al volver del detalle, el foco va al número del voucher visto, como al cerrar un diálogo (WCAG 2.4.3). */
  private enfocarElVoucherVisto(): void {
    const transaccionId = this.porEnfocar;
    if (transaccionId === null) {
      return;
    }
    this.porEnfocar = null;
    afterNextRender(
      {
        write: () =>
          this.anfitrion.nativeElement.querySelector<HTMLElement>(`[data-transaccion="${transaccionId}"]`)?.focus(),
      },
      { injector: this.injector },
    );
  }

  protected async exportar(): Promise<void> {
    if (this.exportando()) {
      return;
    }
    this.exportando.set(true);
    this.errorDeExportacion.set(null);
    try {
      await this.descargas.descargar(this.exportacion(), 'vales-del-corte.xlsx');
    } catch (error) {
      this.errorDeExportacion.set(diagnosticoDe(error));
    } finally {
      this.exportando.set(false);
    }
  }
}
