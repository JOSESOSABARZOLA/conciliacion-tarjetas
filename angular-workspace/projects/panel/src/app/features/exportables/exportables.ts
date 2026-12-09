import { formatearFecha, formatearPeriodo } from '../../shared/formato/formatos';
import { Cargando } from '../../shared/cargando/cargando';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { Icono } from '../../shared/icono/icono';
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
    RouterLink,
    MatButtonModule,
    Encabezado,
    Icono,
  ],
  templateUrl: './exportables.html',
  styles: `
    .seccion .acciones {
      margin-top: 4px;
    }
    .cabecera {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
    }
  `,
})
export class Exportables implements OnInit {
  private readonly api = inject(ExportablesApi);
  private readonly cortes = inject(CortesApi);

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
      return `Periodo: ${periodo}`;
    }
    return contextoDelCorte(corte, 'los Excel del periodo, archivados con su huella');
  });
  protected readonly historial = signal<Pagina<Exportable> | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);

  async ngOnInit(): Promise<void> {
    try {
      const corte = await firstValueFrom(this.cortes.detalle(this.corte()));
      this.bancoId.set(corte.bancoId);
      this.periodo.set(`${formatearFecha(corte.fechaDesde)} a ${formatearFecha(corte.fechaHasta)}`);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
      return;
    }
    await this.verPagina(0);
  }

  protected rutaDeLoConciliado(): string {
    return this.api.rutaDeLoConciliado(this.corte());
  }

  protected rutaDeLosErrores(): string {
    return this.api.rutaDeLosErrores(this.corte());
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
