import { Cargando } from '../../shared/cargando/cargando';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { Icono } from '../../shared/icono/icono';
import { PanelLateral } from '../../shared/panel-lateral/panel-lateral';
import { firstValueFrom } from 'rxjs';
import { AuditoriaApi, FiltrosDeAuditoria } from '../../core/api/auditoria-api';
import { BancosApi } from '../../core/api/bancos-api';
import {
  AccionDeAuditoria,
  Banco,
  DetalleDeEventoDeAuditoria,
  EventoDeAuditoria,
  Pagina,
  UsuarioNombre,
} from '../../core/api/contrato';
import { UsuariosApi } from '../../core/api/usuarios-api';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { aFechaDeLaApi, deFechaDeLaApi, proveerFechas } from '../../core/fechas/fechas';
import { ActivatedRoute, Router } from '@angular/router';
import { DescargaArchivoService } from '../../core/descargas/descarga-archivo';
import { escribirLista, EsquemaDeLista, leerLista } from '../../shared/estado-de-lista/estado-de-lista';
import { Filtros } from '../../shared/filtros/filtros';
import { Comparador, FilaDeComparacion } from '../../shared/comparador/comparador';
import { formatearFecha } from '../../shared/formato/formatos';
import { Paginacion, TAMANOS_DE_PAGINA } from '../../shared/paginacion/paginacion';
import { CabeceraOrdenable } from '../../shared/tablas/cabecera-ordenable';
import { AccionDeFila, AccionesDeFila } from '../../shared/acciones-de-fila/acciones-de-fila';
import { nombreDelCampo } from './nombres-de-los-campos';
import { Alerta } from '../../shared/alerta/alerta';

const FECHA = /^\d{4}-\d{2}-\d{2}$/;

/**
 * Los filtros y la página en la dirección (UXD-24). Los eventos van con su código, separados por coma, y se eligen
 * por su nombre (F15 del cierre; AP-536). Lo que no se reconoce se ignora (DEC-014).
 */
const LISTA_EN_LA_DIRECCION = {
  desde: { tipo: 'patron', parametro: 'desde', patron: FECHA },
  hasta: { tipo: 'patron', parametro: 'hasta', patron: FECHA },
  usuario: { tipo: 'patron', parametro: 'usuario', patron: /^\d{1,9}$/ },
  liquidador: { tipo: 'patron', parametro: 'liquidador', patron: /^\d{1,9}$/ },
  eventos: { tipo: 'patron', parametro: 'eventos', patron: /^[A-Z0-9_]{1,60}(,[A-Z0-9_]{1,60}){0,59}$/ },
  orden: { tipo: 'opcion', parametro: 'sort', opciones: ['createdAt,desc', 'createdAt,asc'] },
  tamano: { tipo: 'numero', parametro: 'size', opciones: TAMANOS_DE_PAGINA },
  pagina: { tipo: 'pagina', parametro: 'page' },
} as const satisfies EsquemaDeLista;

/** Un valor guardado, en texto: lo simple tal cual; lo compuesto, como JSON. */
function enTexto(valor: unknown): string {
  if (valor === null || valor === undefined) {
    return '—';
  }
  return typeof valor === 'object' ? JSON.stringify(valor) : String(valor);
}

/** Un lado que el evento no guardó: no es un cambio, y así se dice. */
const NO_SE_GUARDO = 'No se guardó';

function esObjeto(valor: unknown): valor is Record<string, unknown> {
  return typeof valor === 'object' && valor !== null && !Array.isArray(valor);
}

/**
 * SCR-017: la auditoría (HU-059; AP-231). El detalle de un evento se abre en el panel lateral (rediseño, plan §7). Quién hizo qué y cuándo, con el liquidador de la fila auditada, y el detalle
 * de cada evento tal como se guardó. Solo lectura. Los eventos se filtran eligiéndolos por su nombre, del
 * catálogo del servidor.
 */
@Component({
  selector: 'conc-auditoria',
  // El selector de fecha en dd/mm/aaaa (plan de la iteración 2, 1.4), solo donde se usa.
  providers: [proveerFechas()],
  imports: [
    Alerta,
    AccionesDeFila,
    CabeceraOrdenable,
    Paginacion,
    MatDatepickerModule,
    TarjetaDeDiagnostico,
    Cargando,
    EstadoVacio,
    FechaHoraPipe,
    Filtros,
    Comparador,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    Encabezado,
    Icono,
    PanelLateral,
  ],
  templateUrl: './auditoria.html',
  styles: `
    .filtros {
      margin-bottom: var(--conc-espacio-2);
    }
    .filtros .eventos {
      width: 18rem;
    }
    .codigo {
      color: var(--conc-texto-secundario);
      overflow-wrap: anywhere;
    }
    td .codigo {
      font-size: var(--conc-tamano-leyenda);
      line-height: var(--conc-interlinea-leyenda);
    }
    .ficha {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: var(--conc-espacio-1) var(--conc-espacio-3);
      margin: 0;
    }
    .ficha dt {
      color: var(--conc-texto-secundario);
    }
    .ficha dd {
      margin: 0;
      min-width: 0;
      overflow-wrap: anywhere;
    }
    conc-comparador {
      display: block;
      margin-top: var(--conc-espacio-5);
    }
    .sin-cambio {
      margin: var(--conc-espacio-5) 0 0;
    }
  `,
})
export class Auditoria implements OnInit {
  private readonly api = inject(AuditoriaApi);
  private readonly bancosApi = inject(BancosApi);
  private readonly usuariosApi = inject(UsuariosApi);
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
  protected readonly preparandoExcel = signal(false);
  protected readonly errorDelExcel = signal<Diagnostico | null>(null);

  protected readonly bancos = signal<Banco[]>([]);
  protected readonly usuarios = signal<UsuarioNombre[]>([]);
  /** Las acciones que se auditan, con su nombre, para el filtro. */
  protected readonly acciones = signal<AccionDeAuditoria[]>([]);
  protected readonly pagina = signal<Pagina<EventoDeAuditoria> | null>(null);
  protected readonly detalle = signal<DetalleDeEventoDeAuditoria | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly filtros = new FormGroup({
    desde: new FormControl<Date | null>(null),
    hasta: new FormControl<Date | null>(null),
    usuarioId: new FormControl<number | null>(null),
    bancoId: new FormControl<number | null>(null),
    acciones: new FormControl<string[]>([], { nonNullable: true }),
  });
  private readonly aplicados = signal<FiltrosDeAuditoria>(this.leerFiltros());
  /** Los filtros de la última búsqueda, en palabras, para el resumen de `conc-filtros`. */
  protected readonly activos = computed(() => {
    const aplicados = this.aplicados();
    return [
      aplicados.desde ? `Desde: ${formatearFecha(aplicados.desde)}` : null,
      aplicados.hasta ? `Hasta: ${formatearFecha(aplicados.hasta)}` : null,
      aplicados.usuarioId !== null ? `Usuario: ${this.usuarios().find((usuario) => usuario.id === aplicados.usuarioId)?.nombre ?? aplicados.usuarioId}` : null,
      aplicados.bancoId !== null ? `Liquidador: ${this.nombreDelBanco(aplicados.bancoId)}` : null,
      aplicados.acciones.length > 0 ? `Eventos: ${aplicados.acciones.map((codigo) => this.nombreDeLaAccion(codigo)).join(', ')}` : null,
    ].filter((texto): texto is string => texto !== null);
  });

  /**
   * El antes y el después en una tabla con encabezados, dato por dato, con lo que cambió primero (UXS-15; UXC-26). Se
   * comparan como texto los valores guardados; no se calcula nada. Si falta un lado, no se marca cambio.
   */
  protected readonly cambios = computed<FilaDeComparacion[]>(() => {
    const evento = this.detalle();
    if (!evento || (evento.antes === null && evento.despues === null)) {
      return [];
    }
    const { antes, despues } = evento;
    const unLado = antes === null || despues === null;
    if (!(esObjeto(antes) || antes === null) || !(esObjeto(despues) || despues === null)) {
      const a = antes === null ? NO_SE_GUARDO : enTexto(antes);
      const b = despues === null ? NO_SE_GUARDO : enTexto(despues);
      return [{ dato: 'Valor', a, b, coincide: unLado ? null : a === b }];
    }
    const claves = [...new Set([...Object.keys(antes ?? {}), ...Object.keys(despues ?? {})])];
    return claves.map((clave) => {
      const a = antes === null ? NO_SE_GUARDO : enTexto(antes[clave]);
      const b = despues === null ? NO_SE_GUARDO : enTexto(despues[clave]);
      const nombre = nombreDelCampo(clave);
      return { dato: nombre ?? clave, tecnico: nombre ? clave : undefined, a, b, coincide: unLado ? null : a === b };
    });
  });

  async ngOnInit(): Promise<void> {
    try {
      const [bancos, usuarios, acciones] = await Promise.all([
        firstValueFrom(this.bancosApi.todos()),
        firstValueFrom(this.usuariosApi.nombres()),
        firstValueFrom(this.api.acciones()),
      ]);
      this.bancos.set(bancos);
      this.usuarios.set(usuarios);
      this.acciones.set(acciones);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
    // La dirección manda: se ponen sus filtros y se busca con ellos
    const enLaDireccion = this.enLaDireccion;
    this.filtros.patchValue({
      desde: deFechaDeLaApi(enLaDireccion.desde),
      hasta: deFechaDeLaApi(enLaDireccion.hasta),
      usuarioId: enLaDireccion.usuario === null ? null : Number(enLaDireccion.usuario),
      bancoId: enLaDireccion.liquidador === null ? null : Number(enLaDireccion.liquidador),
      acciones: enLaDireccion.eventos?.split(',') ?? [],
    });
    this.aplicados.set(this.leerFiltros());
    await this.verPagina(enLaDireccion.pagina, false);
  }

  /** Descarga el Excel de la última búsqueda; si falla, se explica (UXA-21). */
  protected async descargarExcel(): Promise<void> {
    this.preparandoExcel.set(true);
    this.errorDelExcel.set(null);
    try {
      await this.descargas.descargar(this.api.rutaDelExcel(this.aplicados()), 'auditoria.xlsx');
    } catch (error) {
      this.errorDelExcel.set(diagnosticoDe(error));
    } finally {
      this.preparandoExcel.set(false);
    }
  }

  private nombreDeLaAccion(codigo: string): string {
    return this.acciones().find((accion) => accion.codigo === codigo)?.descripcion ?? codigo;
  }

  protected nombreDelBanco(id: number | null): string {
    return this.bancos().find((banco) => banco.id === id)?.nombre ?? '—';
  }


  /** Las entradas del contexto, para mostrarlas como lista: con su nombre en palabras si se conoce (M17). */
  protected entradas(contexto: Record<string, string> | null): { clave: string; nombre: string | null; valor: string }[] {
    return Object.entries(contexto ?? {}).map(([clave, valor]) => ({ clave, nombre: nombreDelCampo(clave), valor }));
  }

  /** Lo demás que se puede hacer con un evento, en «Más acciones» (DESIGN.md, Tablas financieras, regla 6). */
  protected masAcciones(evento: EventoDeAuditoria): AccionDeFila[] {
    return [{ texto: 'Filtrar por este evento', ejecutar: () => void this.filtrarPorEvento(evento) }];
  }

  /** Aplica los filtros al cambiar uno. */
  protected async buscar(): Promise<void> {
    // Una fecha a medio escribir no es un filtro: el campo dice qué falta
    if (this.filtros.invalid) {
      return;
    }
    this.aplicados.set(this.leerFiltros());
    this.detalle.set(null);
    await this.verPagina(0);
  }

  protected async limpiar(): Promise<void> {
    this.filtros.reset();
    await this.buscar();
  }

  /** Añade el evento de la fila a los filtros y busca. */
  protected async filtrarPorEvento(evento: EventoDeAuditoria): Promise<void> {
    const acciones = new Set(this.leerFiltros().acciones);
    acciones.add(evento.accion);
    this.filtros.controls.acciones.setValue([...acciones]);
    await this.buscar();
  }

  protected async verDetalle(evento: EventoDeAuditoria): Promise<void> {
    try {
      this.detalle.set(await firstValueFrom(this.api.detalle(evento.id)));
      this.error.set(null);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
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
      const aplicados = this.aplicados();
      void this.router.navigate([], {
        relativeTo: this.ruta,
        queryParams: escribirLista(
          {
            desde: aplicados.desde || null,
            hasta: aplicados.hasta || null,
            usuario: aplicados.usuarioId === null ? null : String(aplicados.usuarioId),
            liquidador: aplicados.bancoId === null ? null : String(aplicados.bancoId),
            eventos: aplicados.acciones.length > 0 ? aplicados.acciones.join(',') : null,
            orden: this.orden(),
            tamano: this.tamano(),
            pagina: numero,
          },
          LISTA_EN_LA_DIRECCION,
        ),
      });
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

  private leerFiltros(): FiltrosDeAuditoria {
    const valor = this.filtros.getRawValue();
    return {
      desde: aFechaDeLaApi(valor.desde),
      hasta: aFechaDeLaApi(valor.hasta),
      usuarioId: valor.usuarioId,
      bancoId: valor.bancoId,
      acciones: valor.acciones,
    };
  }
}
