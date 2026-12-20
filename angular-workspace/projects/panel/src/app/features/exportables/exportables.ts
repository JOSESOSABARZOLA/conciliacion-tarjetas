import { formatearPeriodo, nombreDelCorte } from '../../shared/formato/formatos';
import { Cargando } from '../../shared/cargando/cargando';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { Icono } from '../../shared/icono/icono';
import { BarraDeDescargas, Descarga } from '../../shared/barra-de-descargas/barra-de-descargas';
import { Copiable } from '../../shared/copiable/copiable';
import { DescargaArchivoService } from '../../core/descargas/descarga-archivo';
import { firstValueFrom } from 'rxjs';
import { Exportable, Pagina, TipoDeExportable } from '../../core/api/contrato';
import { CortesApi } from '../../core/api/cortes-api';
import { ExportablesApi } from '../../core/api/exportables-api';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { contextoDelCorte, CortesConocidos, tituloConLiquidador } from '../../core/marco/cortes-conocidos';
import { Paginacion } from '../../shared/paginacion/paginacion';

const NOMBRE_DEL_TIPO: Record<TipoDeExportable, string> = {
  CONCILIADO_PERIODO: 'Lo conciliado',
  ERRORES_NO_CRUZADOS: 'Errores y no cruzados',
};

const TAMANO = 50;

/**
 * SCR-015: los exportables del periodo (HU-052). El Excel de lo conciliado y el de los errores del corte se generan en
 * el servidor, que los archiva con su huella y audita la descarga; debajo, el historial del liquidador. Las columnas son
 * provisionales hasta que VERIS las defina (G-33; AP-228).
 */
@Component({
  selector: 'conc-exportables',
  imports: [
    Paginacion,
    TarjetaDeDiagnostico,
    Cargando,
    EstadoVacio,
    FechaHoraPipe,
    BarraDeDescargas,
    Copiable,
    MatButtonModule,
    Encabezado,
    Icono,
  ],
  templateUrl: './exportables.html',
  styles: `
    .error-de-fila td {
      padding-top: 0;
    }
    .cabecera {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: var(--conc-espacio-2);
    }
  `,
})
export class Exportables implements OnInit {
  private readonly api = inject(ExportablesApi);
  private readonly cortes = inject(CortesApi);
  private readonly descargas = inject(DescargaArchivoService);

  /** Las dos descargas del corte, con lo que descargan y su formato (UXC-31): primero lo conciliado. */
  protected readonly descargasDelCorte: readonly Descarga[] = [
    { clave: 'conciliado', texto: 'Descargar lo conciliado', formato: 'Excel' },
    { clave: 'errores', texto: 'Descargar los errores', formato: 'Excel' },
  ];
  protected readonly preparando = signal<string | null>(null);
  protected readonly errorDeDescarga = signal<Diagnostico | null>(null);
  /** El archivado que se vuelve a descargar, y su error, junto a su fila. */
  protected readonly redescargando = signal<number | null>(null);
  protected readonly errorDeFila = signal<{ id: number; diagnostico: Diagnostico } | null>(null);

  /** El corte de la ruta {@code cortes/:corteId/exportables}. */
  readonly corteId = input.required<string>();

  protected readonly corte = computed(() => Number(this.corteId()));
  protected readonly bancoId = signal<number | null>(null);
  protected readonly periodo = signal<string | null>(null);
  private readonly cortesConocidos = inject(CortesConocidos);
  /** El título y el contexto con el liquidador y las fechas del corte, como el prototipo (iteración 2, 1.6). */
  protected readonly titulo = computed(() =>
    tituloConLiquidador('Exportables', this.cortesConocidos.delCorte(this.corte())),
  );
  protected readonly contexto = computed(() => {
    const corte = this.cortesConocidos.delCorte(this.corte());
    const periodo = this.periodo();
    if (!corte && periodo) {
      return periodo;
    }
    return contextoDelCorte(corte, 'los Excel del periodo, archivados con su huella');
  });
  protected readonly historial = signal<Pagina<Exportable> | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);

  async ngOnInit(): Promise<void> {
    try {
      const corte = await firstValueFrom(this.cortes.detalle(this.corte()));
      this.bancoId.set(corte.bancoId);
      // Las fechas de sus vales, no la semana calculada (AP-442)
      this.periodo.set(nombreDelCorte(corte));
    } catch (error) {
      this.error.set(diagnosticoDe(error));
      return;
    }
    await this.verPagina(0);
  }

  /**
   * Descarga lo conciliado o los errores: el servidor genera el Excel y lo archiva, así que después se vuelve a leer el
   * historial. Si falla, se explica en la barra (UXA-21).
   */
  protected async descargar(clave: string): Promise<void> {
    const conciliado = clave === 'conciliado';
    this.preparando.set(clave);
    this.errorDeDescarga.set(null);
    try {
      await this.descargas.descargar(
        conciliado ? this.api.rutaDeLoConciliado(this.corte()) : this.api.rutaDeLosErrores(this.corte()),
        conciliado ? 'conciliado.xlsx' : 'errores.xlsx',
      );
      if (this.bancoId() !== null) {
        await this.verPagina(0);
      }
    } catch (error) {
      this.errorDeDescarga.set(diagnosticoDe(error));
    } finally {
      this.preparando.set(null);
    }
  }

  /** Vuelve a descargar los bytes archivados, sin generarlos otra vez; el error, junto a su fila. */
  protected async volverADescargar(exportable: Exportable): Promise<void> {
    this.redescargando.set(exportable.id);
    this.errorDeFila.set(null);
    try {
      await this.descargas.descargar(this.api.rutaDelArchivado(exportable.id), `exportable-${exportable.id}.xlsx`);
    } catch (error) {
      this.errorDeFila.set({ id: exportable.id, diagnostico: diagnosticoDe(error) });
    } finally {
      this.redescargando.set(null);
    }
  }

  protected periodoLegible(periodo: string | null): string {
    return formatearPeriodo(periodo);
  }

  protected nombreDelTipo(tipo: TipoDeExportable): string {
    return NOMBRE_DEL_TIPO[tipo];
  }

  protected async verPagina(pagina: number): Promise<void> {
    try {
      this.historial.set(await firstValueFrom(this.api.historial(this.bancoId(), null, pagina, TAMANO)));
      this.error.set(null);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }
}
