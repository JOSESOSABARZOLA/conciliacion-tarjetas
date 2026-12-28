import { Avisos } from '../../core/avisos/avisos';
import { Cargando } from '../../shared/cargando/cargando';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { estadoLegible } from '../../shared/estado/catalogo-de-estados';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { afterNextRender, Component, computed, ElementRef, inject, Injector, linkedSignal, OnInit, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { ActivatedRoute, ParamMap, Router, RouterLink } from '@angular/router';
import { EstadoDeLista, escribirLista, EsquemaDeLista, leerLista } from '../../shared/estado-de-lista/estado-de-lista';
import { Filtros } from '../../shared/filtros/filtros';
import { conMiles } from '../../shared/paginacion/paginacion';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { Icono } from '../../shared/icono/icono';
import { PanelLateral } from '../../shared/panel-lateral/panel-lateral';
import { firstValueFrom } from 'rxjs';
import { ArchivosApi } from '../../core/api/archivos-api';
import { BancosApi } from '../../core/api/bancos-api';
import { ArchivoRecibido, Banco, Pagina } from '../../core/api/contrato';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { DatosDelDetalle, DetalleDeArchivo } from './detalle-de-archivo';
import { AccionesDeArchivo } from './acciones-de-archivo';
import { AnularArchivo } from './anular-archivo';
import { Paginacion, TAMANOS_DE_PAGINA } from '../../shared/paginacion/paginacion';
import { CabeceraOrdenable } from '../../shared/tablas/cabecera-ordenable';
import { MatTooltip } from '@angular/material/tooltip';

const ESTADOS = ['RECIBIDO', 'VALIDADO', 'RECHAZADO', 'PROCESANDO', 'PROCESADO', 'ERROR_PROCESO', 'ANULADO'] as const;

/**
 * La lista en la dirección (UXD-24; UX-04 UXT-03): los filtros, la página, su tamaño y el archivo abierto. Así «Atrás»,
 * recargar o compartir el enlace la devuelven como estaba. Lo que no se reconoce se ignora (DEC-014).
 */
const LISTA_EN_LA_DIRECCION = {
  liquidador: { tipo: 'patron', parametro: 'liquidador', patron: /^\d{1,9}$/ },
  tipo: { tipo: 'patron', parametro: 'tipo', patron: /^(LIQUIDACION|PARTIDAS_ABIERTAS_ERP|ESTADO_CUENTA)$/ },
  estado: { tipo: 'patron', parametro: 'estado', patron: new RegExp(`^(${ESTADOS.join('|')})$`) },
  orden: { tipo: 'opcion', parametro: 'sort', opciones: ['recibidoAt,desc', 'recibidoAt,asc', 'nombreOriginal,asc', 'nombreOriginal,desc', 'estado,asc', 'estado,desc'] },
  tamano: { tipo: 'numero', parametro: 'size', opciones: TAMANOS_DE_PAGINA },
  pagina: { tipo: 'pagina', parametro: 'page' },
  archivo: { tipo: 'patron', parametro: 'archivo', patron: /^\d{1,12}$/ },
} as const satisfies EsquemaDeLista;

type ListaDeArchivos = EstadoDeLista<typeof LISTA_EN_LA_DIRECCION>;

/**
 * SCR-003: los archivos recibidos, con filtros, su detalle, su descarga y su anulación (HU-002, HU-003). El detalle se
 * abre en el panel lateral, junto a la lista (rediseño, plan §7).
 */
@Component({
  selector: 'conc-ingesta',
  imports: [
    Filtros,
    Paginacion,
    TarjetaDeDiagnostico,
    EtiquetaDeEstado,
    EstadoVacio,
    Cargando,
    FechaHoraPipe,
    ImportePipe,
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatSelectModule,
    Encabezado,
    Icono,
    PanelLateral,
    DetalleDeArchivo,
    AccionesDeArchivo,
    AnularArchivo,
    CabeceraOrdenable,
    MatTooltip,
  ],
  templateUrl: './ingesta.html',
  styles: `
    .filtros {
      margin: 0;
    }
    /* El nombre, en una línea con recorte al final (M16); completo, en el tooltip y en el panel */
    .abre-detalle {
      display: block;
      font-weight: var(--conc-peso-normal);
    }
  `,
})
export class Ingesta implements OnInit {
  private readonly archivos = inject(ArchivosApi);
  private readonly bancosApi = inject(BancosApi);
  private readonly sesion = inject(Sesion);
  private readonly avisos = inject(Avisos);
  private readonly ruta = inject(ActivatedRoute);
  private readonly router = inject(Router);
  protected readonly tamanos = TAMANOS_DE_PAGINA;
  protected readonly conMiles = conMiles;
  /** El estado de la lista que se leyó de la dirección. */
  protected readonly lista = signal<ListaDeArchivos>(leerLista(this.ruta.snapshot.queryParamMap, LISTA_EN_LA_DIRECCION));
  /** Lo que identifica la página cargada: si cambia, se vuelve a pedir. Abrir un archivo no la cambia. */
  private paginaCargada: string | null = null;

  protected readonly tipos = [
    { valor: 'LIQUIDACION', etiqueta: 'Liquidación del liquidador' },
    { valor: 'PARTIDAS_ABIERTAS_ERP', etiqueta: 'Cuentas por cobrar del ERP' },
    { valor: 'ESTADO_CUENTA', etiqueta: 'Estado de cuenta del banco receptor' },
  ];
  protected readonly estados = ESTADOS;
  protected readonly filtros = new FormGroup({
    bancoId: new FormControl<number | null>(null),
    tipo: new FormControl<string | null>(null),
    estado: new FormControl<string | null>(null),
  });
  protected readonly bancos = signal<Banco[]>([]);
  protected readonly pagina = signal<Pagina<ArchivoRecibido> | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly puedeOperar = signal(false);
  /** El archivo abierto en el panel lateral, o nulo si está cerrado. */
  protected readonly detalle = signal<DatosDelDetalle | null>(null);
  private readonly archivoAbierto = computed(() => this.detalle()?.archivo.id ?? null);
  /** Si el panel está confirmando la anulación (UXM-21). Con otro archivo, o al cerrarse, empieza de nuevo. */
  protected readonly anulando = linkedSignal({ source: this.archivoAbierto, computation: () => false });
  private readonly anulacion = viewChild(AnularArchivo);
  private readonly anfitrion = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly inyector = inject(Injector);

  /** Los filtros activos, en palabras, para el resumen de `conc-filtros`. */
  protected readonly activos = computed(() => {
    const lista = this.lista();
    return [
      lista.liquidador ? `Liquidador: ${this.liquidadorPorId(Number(lista.liquidador))}` : null,
      lista.tipo ? `Tipo: ${this.nombreDelTipo(lista.tipo)}` : null,
      lista.estado ? `Estado: ${this.nombreDelEstado(lista.estado)}` : null,
    ].filter((texto): texto is string => texto !== null);
  });

  constructor() {
    // Lo que elige la persona va a la dirección; la dirección manda (UXT-03)
    this.filtros.valueChanges.pipe(takeUntilDestroyed()).subscribe((valores) =>
      this.navegar({
        liquidador: valores.bancoId === null || valores.bancoId === undefined ? null : String(valores.bancoId),
        tipo: valores.tipo ?? null,
        estado: valores.estado ?? null,
        pagina: 0,
        archivo: null,
      }),
    );
    this.ruta.queryParamMap.pipe(takeUntilDestroyed()).subscribe((mapa) => void this.alCambiarLaDireccion(mapa));
  }

  async ngOnInit(): Promise<void> {
    this.puedeOperar.set(this.sesion.tieneRol(OPERAN));
    try {
      this.bancos.set(await firstValueFrom(this.bancosApi.todos()));
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
    // Con los nombres de los liquidadores, el archivo abierto los muestra bien
    this.abrirElDeLaDireccion();
  }

  protected nombreDelTipo(tipo: string): string {
    return this.tipos.find((opcion) => opcion.valor === tipo)?.etiqueta ?? tipo;
  }

  protected nombreDelEstado(estado: string): string {
    return estadoLegible('archivo', estado).etiqueta;
  }

  protected liquidador(archivo: ArchivoRecibido): string {
    if (archivo.bancoId === null) {
      return 'ERP (pack común)';
    }
    return this.liquidadorPorId(archivo.bancoId);
  }

  private liquidadorPorId(bancoId: number): string {
    return this.bancos().find((banco) => banco.id === bancoId)?.nombre ?? `Liquidador ${bancoId}`;
  }

  /** La dirección cambió: los filtros se ponen como dicen, la página se pide si cambió y se abre el archivo pedido. */
  private async alCambiarLaDireccion(mapa: ParamMap): Promise<void> {
    const lista = leerLista(mapa, LISTA_EN_LA_DIRECCION);
    this.lista.set(lista);
    this.ponerLosFiltros(lista);
    const clave = JSON.stringify([lista.liquidador, lista.tipo, lista.estado, lista.orden, lista.tamano, lista.pagina]);
    if (clave !== this.paginaCargada) {
      this.paginaCargada = clave;
      await this.cargarPagina(lista);
    }
    this.abrirElDeLaDireccion();
  }

  private ponerLosFiltros(lista: ListaDeArchivos): void {
    this.filtros.setValue(
      { bancoId: lista.liquidador ? Number(lista.liquidador) : null, tipo: lista.tipo, estado: lista.estado },
      { emitEvent: false },
    );
  }

  /**
   * Abre el archivo de `?archivo=` si está en la página cargada. No hay una operación para pedir un archivo por su
   * número, así que uno de otra página no se abre: queda la lista.
   */
  private abrirElDeLaDireccion(): void {
    const id = this.lista().archivo;
    const archivo = id ? this.pagina()?.content.find((uno) => uno.id === Number(id)) : undefined;
    this.detalle.set(
      archivo
        ? { archivo, liquidador: this.liquidador(archivo), tipo: this.nombreDelTipo(archivo.tipo), puedeAnular: this.puedeOperar() }
        : null,
    );
  }

  /** Cambia la dirección, y con ella la lista y el panel: si hay un motivo escrito, el paso lo avisa antes. */
  private navegar(cambios: Partial<ListaDeArchivos>): void {
    const ir = (): void => this.irA(cambios);
    const anulacion = this.anulacion();
    if (anulacion) {
      // Si se queda, los filtros vuelven a decir lo que muestra la lista
      anulacion.pedirSalida(ir, () => this.ponerLosFiltros(this.lista()));
    } else {
      ir();
    }
  }

  private irA(cambios: Partial<ListaDeArchivos>): void {
    void this.router.navigate([], {
      relativeTo: this.ruta,
      queryParams: escribirLista({ ...this.lista(), ...cambios }, LISTA_EN_LA_DIRECCION),
    });
  }

  /** Al cambiar de pantalla con un motivo escrito. Con la sesión cerrada no se pregunta: hay que entrar otra vez. */
  puedeSalir(): boolean | Promise<boolean> {
    const anulacion = this.anulacion();
    if (!anulacion?.perderiaTexto() || !this.sesion.usuario()) {
      return true;
    }
    return new Promise((responder) => anulacion.pedirSalida(() => responder(true), () => responder(false)));
  }

  protected limpiarFiltros(): void {
    this.navegar({ liquidador: null, tipo: null, estado: null, pagina: 0, archivo: null });
  }

  protected cambiarTamano(tamano: number): void {
    this.navegar({ tamano: tamano as ListaDeArchivos['tamano'], pagina: 0 });
  }

  /** Ordena el servidor la lista entera (N08): se vuelve a la primera página. */
  protected ordenar(orden: string): void {
    this.navegar({ orden, pagina: 0, archivo: null });
  }

  protected verPagina(numero: number): void {
    this.navegar({ pagina: numero, archivo: null });
  }

  private async cargarPagina(lista: ListaDeArchivos): Promise<void> {
    try {
      this.pagina.set(
        await firstValueFrom(
          this.archivos.lista(
            { bancoId: lista.liquidador ? Number(lista.liquidador) : null, tipo: lista.tipo, estado: lista.estado },
            lista.pagina,
            lista.tamano,
            lista.orden,
          ),
        ),
      );
      this.error.set(null);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }


  protected verDetalle(archivo: ArchivoRecibido): void {
    this.navegar({ archivo: String(archivo.id) });
  }

  protected cerrarDetalle(): void {
    this.navegar({ archivo: null });
  }

  /** Se deja sin anular: vuelven las acciones del archivo, con el foco en la que abrió la confirmación. */
  protected dejarDeAnular(): void {
    this.anulando.set(false);
    afterNextRender(
      { write: () => this.anfitrion.nativeElement.querySelector<HTMLElement>('conc-acciones-de-archivo .anular')?.focus() },
      { injector: this.inyector },
    );
  }

  /** Se anuló desde el panel: se cierra, se avisa y la lista se vuelve a leer con el estado nuevo. */
  protected async alAnular(archivo: ArchivoRecibido): Promise<void> {
    this.avisos.exito(`${archivo.nombreOriginal} anulado.`);
    await this.cargarPagina(this.lista());
    // Ya se anuló: no hay un motivo que perder
    this.irA({ archivo: null });
  }
}
