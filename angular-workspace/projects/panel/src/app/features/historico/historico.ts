import { Cargando } from '../../shared/cargando/cargando';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { DominioDeEstado, estadosDelDominio } from '../../shared/estado/catalogo-de-estados';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { Icono } from '../../shared/icono/icono';
import { firstValueFrom } from 'rxjs';
import { ArchivosApi } from '../../core/api/archivos-api';
import { BancosApi } from '../../core/api/bancos-api';
import { Banco, ElementoDelHistorico, Pagina, TipoDelHistorico } from '../../core/api/contrato';
import { ExportablesApi } from '../../core/api/exportables-api';
import { ExportacionesApi } from '../../core/api/exportaciones-api';
import { FiltrosDelHistorico, HistoricoApi } from '../../core/api/historico-api';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { aFechaDeLaApi, deFechaDeLaApi, proveerFechas } from '../../core/fechas/fechas';
import { DescargaArchivoService } from '../../core/descargas/descarga-archivo';
import { escribirLista, EsquemaDeLista, leerLista } from '../../shared/estado-de-lista/estado-de-lista';
import { Filtros } from '../../shared/filtros/filtros';
import { formatearFecha } from '../../shared/formato/formatos';
import { conMiles, Paginacion, TAMANOS_DE_PAGINA } from '../../shared/paginacion/paginacion';
import { CabeceraOrdenable } from '../../shared/tablas/cabecera-ordenable';
import { columnasConDatos } from '../../shared/tablas/columnas-con-datos';
import { Alerta } from '../../shared/alerta/alerta';

const NOMBRE_DEL_TIPO: Record<TipoDelHistorico, string> = {
  CORRIDA: 'Corrida',
  ARCHIVO: 'Archivo recibido',
  DESCARGA_RPA: 'Descarga automática',
  EXPORTACION: 'Archivo al ERP',
  EXPORTABLE: 'Exportable',
};


const DOMINIO_DEL_TIPO: Record<TipoDelHistorico, DominioDeEstado> = {
  CORRIDA: 'corrida',
  ARCHIVO: 'archivo',
  DESCARGA_RPA: 'descarga',
  EXPORTACION: 'exportacion',
  EXPORTABLE: 'exportable',
};

const FECHA = /^\d{4}-\d{2}-\d{2}$/;

/**
 * Los filtros y la página en la dirección (UXD-24): «Atrás», recargar o compartir el enlace devuelven la búsqueda.
 * Lo que no se reconoce se ignora (DEC-014).
 */
const LISTA_EN_LA_DIRECCION = {
  liquidador: { tipo: 'patron', parametro: 'liquidador', patron: /^\d{1,9}$/ },
  desde: { tipo: 'patron', parametro: 'desde', patron: FECHA },
  hasta: { tipo: 'patron', parametro: 'hasta', patron: FECHA },
  tipo: { tipo: 'opcion', parametro: 'tipo', opciones: ['', ...Object.keys(NOMBRE_DEL_TIPO)] },
  estado: { tipo: 'patron', parametro: 'estado', patron: /^[A-Z_]{1,40}$/ },
  texto: { tipo: 'texto', parametro: 'texto', largo: 200 },
  orden: { tipo: 'opcion', parametro: 'sort', opciones: ['fecha,desc', 'fecha,asc'] },
  tamano: { tipo: 'numero', parametro: 'size', opciones: TAMANOS_DE_PAGINA },
  pagina: { tipo: 'pagina', parametro: 'page' },
} as const satisfies EsquemaDeLista;

/** Adónde lleva «Abrir» y qué original se descarga, según el tipo. */
interface Destino {
  ruta: (string | number)[] | null;
  /** Lo que la pantalla de destino abre al llegar: ese archivo o esa corrida (F45 del cierre). */
  parametros?: Record<string, number>;
  original: string | null;
  /** El nombre por omisión del original, si el servidor no lo da. */
  nombre: string;
}

/**
 * SCR-016: el histórico (HU-053; AP-231). Busca cualquier corrida, archivo, descarga automática, exportación o
 * exportable pasado, lo abre según su tipo y descarga el original archivado. La depuración por retención aún no existe
 * (Q-59).
 */
@Component({
  selector: 'conc-historico',
  // El selector de fecha en dd/mm/aaaa (plan de la iteración 2, 1.4), solo donde se usa.
  providers: [proveerFechas()],
  imports: [
    Alerta,
    CabeceraOrdenable,
    Paginacion,
    MatDatepickerModule,
    TarjetaDeDiagnostico,
    Cargando,
    EstadoVacio,
    EtiquetaDeEstado,
    FechaHoraPipe,
    FechaPipe,
    ReactiveFormsModule,
    RouterLink,
    Filtros,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    Encabezado,
    Icono,
  ],
  templateUrl: './historico.html',
  styles: `
    /* El resumen no tiene otro sitio donde leerse completo: en dos líneas dentro de los 40 px de la fila (M18) */
    .en-dos-lineas {
      --conc-ancho-en-dos-lineas: 21rem;
      overflow-wrap: anywhere;
    }
    .total {
      margin: 0 0 var(--conc-espacio-2);
    }
    .error-de-fila td {
      padding-top: 0;
    }
  `,
})
export class Historico implements OnInit {
  private readonly api = inject(HistoricoApi);
  private readonly bancosApi = inject(BancosApi);
  private readonly archivos = inject(ArchivosApi);
  private readonly exportaciones = inject(ExportacionesApi);
  private readonly exportables = inject(ExportablesApi);
  private readonly sesion = inject(Sesion);
  private readonly ruta = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly descargas = inject(DescargaArchivoService);
  private readonly enLaDireccion = leerLista(this.ruta.snapshot.queryParamMap, LISTA_EN_LA_DIRECCION);
  private ultimoPedido = 0;
  /** Las filas por página, en la dirección (N10). */
  protected readonly tamanos = TAMANOS_DE_PAGINA;
  private readonly tamano = signal(this.enLaDireccion.tamano);
  /** El orden que se pide al servidor, en la dirección (N08). */
  protected readonly orden = signal(this.enLaDireccion.orden);

  protected readonly tipos = Object.entries(NOMBRE_DEL_TIPO) as [TipoDelHistorico, string][];
  protected readonly bancos = signal<Banco[]>([]);
  protected readonly pagina = signal<Pagina<ElementoDelHistorico> | null>(null);
  /** «Depurado» solo si algún elemento de la página lo está (plan de la iteración 2, 1.11). */
  protected readonly columnas = computed(() =>
    columnasConDatos(this.pagina()?.content ?? [], { depurado: (elemento) => elemento.depuradoAt }),
  );
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly filtros = new FormGroup({
    bancoId: new FormControl<number | null>(null),
    desde: new FormControl<Date | null>(null),
    hasta: new FormControl<Date | null>(null),
    tipo: new FormControl<TipoDelHistorico | ''>('', { nonNullable: true }),
    estado: new FormControl({ value: '', disabled: true }, { nonNullable: true }),
    texto: new FormControl('', { nonNullable: true }),
  });
  /**
   * Los estados del tipo elegido: el mismo código significa cosas distintas en cada tipo, así que sin tipo no se filtra
   * por estado (plan de la iteración 2, 1.14).
   */
  protected readonly estadosDelTipo = signal<{ codigo: string; nombre: string }[]>([]);
  /** Los filtros de la última búsqueda: los usa el Excel. */
  private readonly aplicados = signal<FiltrosDelHistorico>(this.filtrosDeLaApi());
  /** Los filtros de la última búsqueda, en palabras, para el resumen de `conc-filtros`. */
  protected readonly activos = computed(() => {
    const aplicados = this.aplicados();
    const tipo = aplicados.tipo as TipoDelHistorico | '';
    return [
      aplicados.bancoId !== null ? `Liquidador: ${this.nombreDelBanco(aplicados.bancoId)}` : null,
      aplicados.desde ? `Desde: ${formatearFecha(aplicados.desde)}` : null,
      aplicados.hasta ? `Hasta: ${formatearFecha(aplicados.hasta)}` : null,
      tipo ? `Tipo: ${NOMBRE_DEL_TIPO[tipo]}` : null,
      aplicados.estado && tipo ? `Estado: ${this.nombreDelEstado(tipo, aplicados.estado)}` : null,
      aplicados.texto ? `Texto: «${aplicados.texto}»` : null,
    ].filter((texto): texto is string => texto !== null);
  });
  /** El total del servidor, que se anuncia al buscar. */
  protected readonly total = computed(() => {
    const total = this.pagina()?.totalElements;
    return total === undefined ? null : `${conMiles(total)} ${total === 1 ? 'resultado' : 'resultados'}`;
  });
  protected readonly preparandoExcel = signal(false);
  protected readonly errorDelExcel = signal<Diagnostico | null>(null);
  protected readonly descargandoOriginal = signal<string | null>(null);
  protected readonly errorDeFila = signal<{ clave: string; diagnostico: Diagnostico } | null>(null);

  constructor() {
    this.filtros.controls.tipo.valueChanges.subscribe((tipo) => {
      const estado = this.filtros.controls.estado;
      this.estadosDelTipo.set(tipo ? estadosDelDominio(DOMINIO_DEL_TIPO[tipo]) : []);
      estado.setValue('');
      if (tipo) {
        estado.enable();
      } else {
        estado.disable();
      }
    });
  }

  async ngOnInit(): Promise<void> {
    try {
      this.bancos.set(await firstValueFrom(this.bancosApi.todos()));
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
    // La dirección manda: se ponen sus filtros y se busca con ellos
    const enLaDireccion = this.enLaDireccion;
    const tipo = enLaDireccion.tipo as TipoDelHistorico | '';
    this.filtros.patchValue({
      bancoId: enLaDireccion.liquidador === null ? null : Number(enLaDireccion.liquidador),
      desde: deFechaDeLaApi(enLaDireccion.desde),
      hasta: deFechaDeLaApi(enLaDireccion.hasta),
      tipo,
      texto: enLaDireccion.texto,
    });
    if (enLaDireccion.estado && this.estadosDelTipo().some((estado) => estado.codigo === enLaDireccion.estado)) {
      this.filtros.controls.estado.setValue(enLaDireccion.estado);
    }
    this.aplicados.set(this.filtrosDeLaApi());
    await this.verPagina(enLaDireccion.pagina, false);
  }

  /** Descarga el Excel de la última búsqueda; si falla, se explica (UXA-21). */
  protected async descargarExcel(): Promise<void> {
    this.preparandoExcel.set(true);
    this.errorDelExcel.set(null);
    try {
      await this.descargas.descargar(this.api.rutaDelExcel(this.aplicados()), 'historico.xlsx');
    } catch (error) {
      this.errorDelExcel.set(diagnosticoDe(error));
    } finally {
      this.preparandoExcel.set(false);
    }
  }

  protected claveDe(elemento: ElementoDelHistorico): string {
    return `${elemento.tipo}-${elemento.id}`;
  }

  /** Descarga el original archivado; el error, junto a su fila. */
  protected async descargarOriginal(elemento: ElementoDelHistorico, destino: Destino): Promise<void> {
    if (!destino.original) {
      return;
    }
    const clave = this.claveDe(elemento);
    this.descargandoOriginal.set(clave);
    this.errorDeFila.set(null);
    try {
      await this.descargas.descargar(destino.original, destino.nombre);
    } catch (error) {
      this.errorDeFila.set({ clave, diagnostico: diagnosticoDe(error) });
    } finally {
      this.descargandoOriginal.set(null);
    }
  }

  private nombreDelEstado(tipo: TipoDelHistorico, codigo: string): string {
    return estadosDelDominio(DOMINIO_DEL_TIPO[tipo]).find((estado) => estado.codigo === codigo)?.nombre ?? codigo;
  }

  protected nombreDelTipo(tipo: TipoDelHistorico): string {
    return NOMBRE_DEL_TIPO[tipo];
  }

  /** El estado de cada elemento se lee en el dominio de su tipo (CUI-22). */
  protected dominioDelEstado(tipo: TipoDelHistorico): DominioDeEstado {
    return DOMINIO_DEL_TIPO[tipo];
  }

  protected nombreDelBanco(id: number | null): string {
    return this.bancos().find((banco) => banco.id === id)?.nombre ?? '—';
  }


  protected destino(elemento: ElementoDelHistorico): Destino {
    switch (elemento.tipo) {
      case 'CORRIDA':
        return {
          ruta: elemento.corteId === null ? null : ['/cortes', elemento.corteId],
          parametros: { corrida: elemento.id },
          original: null,
          nombre: '',
        };
      case 'ARCHIVO':
        return {
          ruta: ['/ingesta'],
          parametros: { archivo: elemento.id },
          original: this.archivos.contenido(elemento.id),
          nombre: `archivo-${elemento.id}`,
        };
      case 'EXPORTACION':
        return {
          ruta: elemento.corteId === null ? null : ['/cortes', elemento.corteId, 'erp'],
          original: this.sesion.tieneRol(OPERAN) ? this.exportaciones.rutaDelArchivo(elemento.id) : null,
          nombre: `exportacion-${elemento.id}.csv`,
        };
      case 'EXPORTABLE':
        return {
          ruta: elemento.corteId === null ? null : ['/cortes', elemento.corteId, 'exportables'],
          original: this.exportables.rutaDelArchivado(elemento.id),
          nombre: `exportable-${elemento.id}.xlsx`,
        };
      default:
        return { ruta: null, original: null, nombre: '' };
    }
  }

  /** Aplica los filtros: una lista o una fecha, al cambiar; el texto, con Intro o al salir del campo. */
  protected async buscar(): Promise<void> {
    // Una fecha a medio escribir no es un filtro: el campo dice qué falta
    if (this.filtros.invalid) {
      return;
    }
    this.aplicados.set(this.filtrosDeLaApi());
    await this.verPagina(0);
  }

  /** La búsqueda aplicada y la página, a la dirección. */
  private escribirEnLaDireccion(pagina: number): void {
    const aplicados = this.aplicados();
    void this.router.navigate([], {
      relativeTo: this.ruta,
      queryParams: escribirLista(
        {
          liquidador: aplicados.bancoId === null ? null : String(aplicados.bancoId),
          desde: aplicados.desde || null,
          hasta: aplicados.hasta || null,
          tipo: aplicados.tipo ?? '',
          estado: aplicados.estado || null,
          texto: aplicados.texto ?? '',
          orden: this.orden(),
          tamano: this.tamano(),
          pagina,
        },
        LISTA_EN_LA_DIRECCION,
      ),
    });
  }

  /** Los filtros como los pide la API: las fechas en `AAAA-MM-DD`. */
  private filtrosDeLaApi(): FiltrosDelHistorico {
    const valor = this.filtros.getRawValue();
    return { ...valor, desde: aFechaDeLaApi(valor.desde), hasta: aFechaDeLaApi(valor.hasta) };
  }

  protected async limpiar(): Promise<void> {
    this.filtros.reset();
    await this.buscar();
  }

  protected cambiarTamano(tamano: number): void {
    this.tamano.set(tamano);
    void this.verPagina(0);
  }

  protected ordenar(orden: string): void {
    this.orden.set(orden);
    void this.verPagina(0);
  }

  protected async verPagina(numero: number, escribir = true): Promise<void> {
    if (escribir) {
      this.escribirEnLaDireccion(numero);
    }
    // Los filtros se aplican al cambiar: la respuesta de una búsqueda anterior no pisa la última
    const pedido = ++this.ultimoPedido;
    try {
      const pagina = await firstValueFrom(this.api.buscar(this.aplicados(), numero, this.tamano(), this.orden()));
      if (pedido === this.ultimoPedido) {
        this.pagina.set(pagina);
        this.error.set(null);
      }
    } catch (error) {
      if (pedido === this.ultimoPedido) {
        this.error.set(diagnosticoDe(error));
      }
    }
  }
}
