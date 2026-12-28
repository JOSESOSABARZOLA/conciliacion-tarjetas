import { formatearPeriodo } from '../../shared/formato/formatos';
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
import { Paginacion, TAMANOS_DE_PAGINA } from '../../shared/paginacion/paginacion';
import { escribirLista, EsquemaDeLista, leerLista } from '../../shared/estado-de-lista/estado-de-lista';
import { ActivatedRoute, Router } from '@angular/router';
import { Alerta } from '../../shared/alerta/alerta';

const NOMBRE_DEL_TIPO: Record<TipoDeExportable, string> = {
  CONCILIADO_PERIODO: 'Lo conciliado',
  ERRORES_NO_CRUZADOS: 'Errores y no cruzados',
};

/** Las filas por página y la página del historial, en la dirección (N10); lo que no se reconoce se ignora (DEC-014). */
const LISTA_EN_LA_DIRECCION = {
  tamano: { tipo: 'numero', parametro: 'size', opciones: TAMANOS_DE_PAGINA },
  pagina: { tipo: 'pagina', parametro: 'page' },
} as const satisfies EsquemaDeLista;

/**
 * SCR-015: los exportables del periodo (HU-052). El Excel de lo conciliado y el de los errores del corte se generan en
 * el servidor, que los archiva con su huella y audita la descarga; debajo, el historial del liquidador. Las columnas son
 * provisionales hasta que VERIS las defina (G-33; AP-228).
 */
@Component({
  selector: 'conc-exportables',
  imports: [
    Alerta,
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
  private readonly ruta = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly enLaDireccion = leerLista(this.ruta.snapshot.queryParamMap, LISTA_EN_LA_DIRECCION);
  /** Las filas por página, en la dirección (N10). */
  protected readonly tamanos = TAMANOS_DE_PAGINA;
  private readonly tamano = signal(this.enLaDireccion.tamano);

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
  protected readonly historial = signal<Pagina<Exportable> | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);

  async ngOnInit(): Promise<void> {
    try {
      const corte = await firstValueFrom(this.cortes.detalle(this.corte()));
      this.bancoId.set(corte.bancoId);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
      return;
    }
    await this.verPagina(this.enLaDireccion.pagina, false);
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

  protected cambiarTamano(tamano: number): void {
    this.tamano.set(tamano);
    void this.verPagina(0);
  }

  protected async verPagina(pagina: number, escribir = true): Promise<void> {
    if (escribir) {
      void this.router.navigate([], {
        relativeTo: this.ruta,
        queryParams: escribirLista({ tamano: this.tamano(), pagina }, LISTA_EN_LA_DIRECCION),
        queryParamsHandling: 'merge',
      });
    }
    try {
      this.historial.set(await firstValueFrom(this.api.historial(this.bancoId(), null, pagina, this.tamano())));
      this.error.set(null);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }
}
