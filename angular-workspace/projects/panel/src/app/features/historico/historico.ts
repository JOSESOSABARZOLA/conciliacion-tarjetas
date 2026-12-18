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
import { RouterLink } from '@angular/router';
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
import { aFechaDeLaApi, proveerFechas } from '../../core/fechas/fechas';
import { Paginacion } from '../../shared/paginacion/paginacion';
import { columnasConDatos } from '../../shared/tablas/columnas-con-datos';

const NOMBRE_DEL_TIPO: Record<TipoDelHistorico, string> = {
  CORRIDA: 'Corrida',
  ARCHIVO: 'Archivo recibido',
  DESCARGA_RPA: 'Descarga automática',
  EXPORTACION: 'Archivo al ERP',
  EXPORTABLE: 'Exportable',
};

const TAMANO = 50;

const DOMINIO_DEL_TIPO: Record<TipoDelHistorico, DominioDeEstado> = {
  CORRIDA: 'corrida',
  ARCHIVO: 'archivo',
  DESCARGA_RPA: 'descarga',
  EXPORTACION: 'exportacion',
  EXPORTABLE: 'exportable',
};

/** Adónde lleva «Abrir» y qué original se descarga, según el tipo. */
interface Destino {
  ruta: (string | number)[] | null;
  original: string | null;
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
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    Encabezado,
    Icono,
  ],
  templateUrl: './historico.html',
  styles: `
    .filtros {
      margin-bottom: 8px;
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
    await this.verPagina(0);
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

  protected rutaDelExcel(): string {
    return this.api.rutaDelExcel(this.aplicados());
  }

  protected destino(elemento: ElementoDelHistorico): Destino {
    switch (elemento.tipo) {
      case 'CORRIDA':
        return { ruta: elemento.corteId === null ? null : ['/cortes', elemento.corteId], original: null };
      case 'ARCHIVO':
        return { ruta: ['/ingesta'], original: this.archivos.contenido(elemento.id) };
      case 'EXPORTACION':
        return {
          ruta: elemento.corteId === null ? null : ['/cortes', elemento.corteId, 'erp'],
          original: this.sesion.tieneRol(OPERAN) ? this.exportaciones.rutaDelArchivo(elemento.id) : null,
        };
      case 'EXPORTABLE':
        return {
          ruta: elemento.corteId === null ? null : ['/cortes', elemento.corteId, 'exportables'],
          original: this.exportables.rutaDelArchivado(elemento.id),
        };
      default:
        return { ruta: null, original: null };
    }
  }

  protected async buscar(): Promise<void> {
    this.aplicados.set(this.filtrosDeLaApi());
    await this.verPagina(0);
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

  protected async verPagina(numero: number): Promise<void> {
    try {
      this.pagina.set(await firstValueFrom(this.api.buscar(this.aplicados(), numero, TAMANO)));
      this.error.set(null);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }
}
