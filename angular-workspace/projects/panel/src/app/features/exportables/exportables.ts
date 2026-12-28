import { formatearPeriodo } from '../../shared/formato/formatos';
import { Cargando } from '../../shared/cargando/cargando';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { Component, computed, ElementRef, inject, input, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { Icono } from '../../shared/icono/icono';
import { Copiable } from '../../shared/copiable/copiable';
import { DescargaArchivoService } from '../../core/descargas/descarga-archivo';
import { firstValueFrom } from 'rxjs';
import { CorteDetalle, Exportable, Pagina, TipoDeExportable } from '../../core/api/contrato';
import { CorridasApi } from '../../core/api/corridas-api';
import { CortesApi } from '../../core/api/cortes-api';
import { EstadoDeCuentaApi } from '../../core/api/estado-de-cuenta-api';
import { ExportablesApi } from '../../core/api/exportables-api';
import { Avisos } from '../../core/avisos/avisos';
import { diagnosticoDe } from '../../core/http/problema';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { Paginacion, TAMANOS_DE_PAGINA } from '../../shared/paginacion/paginacion';
import { escribirLista, EsquemaDeLista, leerLista } from '../../shared/estado-de-lista/estado-de-lista';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Alerta } from '../../shared/alerta/alerta';
import { CorteActual } from '../corte/corte-actual';
import { faltaParaLaPlantilla } from '../estado-cuenta/falta-para-la-plantilla';
import { ClaveDeReporte, EstadoDeLaPlantilla, gruposDeReportes, Reporte, ultimaCompletada } from './reportes-del-corte';

const NOMBRE_DEL_TIPO: Record<TipoDeExportable, string> = {
  CONCILIADO_PERIODO: 'Lo conciliado',
  ERRORES_NO_CRUZADOS: 'Los errores',
};

/** Las filas por página y la página del historial, en la dirección (N10); lo que no se reconoce se ignora (DEC-014). */
const LISTA_EN_LA_DIRECCION = {
  tamano: { tipo: 'numero', parametro: 'size', opciones: TAMANOS_DE_PAGINA },
  pagina: { tipo: 'pagina', parametro: 'page' },
} as const satisfies EsquemaDeLista;

/**
 * SCR-015: los reportes del corte (HU-052; N13 a N16), en un solo lugar y por quién los usa. Cada uno conserva la
 * condición y el permiso que tenía en su pantalla: el que todavía no se puede bajar dice por qué y dónde se resuelve.
 * Debajo, el historial de los que el servidor archiva con su huella: lo conciliado y los errores, con columnas
 * provisionales hasta que VERIS las defina (G-33; AP-228). La ruta sigue siendo `exportables`.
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
    Copiable,
    MatButtonModule,
    Encabezado,
    Icono,
    RouterLink,
  ],
  templateUrl: './exportables.html',
  styleUrl: './exportables.scss',
})
export class Exportables implements OnInit {
  private readonly api = inject(ExportablesApi);
  private readonly cortes = inject(CortesApi);
  private readonly corridas = inject(CorridasApi);
  private readonly estadoDeCuenta = inject(EstadoDeCuentaApi);
  private readonly sesion = inject(Sesion);
  private readonly avisos = inject(Avisos);
  private readonly descargas = inject(DescargaArchivoService);
  private readonly elemento = inject<ElementRef<HTMLElement>>(ElementRef);
  /** El corte compartido con las demás pestañas; fuera del espacio del corte (pruebas), se pide aquí. */
  private readonly corteActual = inject(CorteActual, { optional: true });
  private readonly ruta = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly enLaDireccion = leerLista(this.ruta.snapshot.queryParamMap, LISTA_EN_LA_DIRECCION);
  /** Las filas por página, en la dirección (N10). */
  protected readonly tamanos = TAMANOS_DE_PAGINA;
  private readonly tamano = signal(this.enLaDireccion.tamano);

  /** El corte de la ruta {@code cortes/:corteId/exportables}. */
  readonly corteId = input.required<string>();
  protected readonly corte = computed(() => Number(this.corteId()));

  private readonly detalle = signal<CorteDetalle | null>(null);
  private readonly plantilla = signal<EstadoDeLaPlantilla>({ que: 'LEYENDO' });
  protected readonly opera = this.sesion.tieneRol(OPERAN);
  protected readonly grupos = computed(() => {
    const corte = this.corteActual?.corte() ?? this.detalle();
    return corte && gruposDeReportes(corte, this.opera, this.plantilla());
  });
  protected readonly errorDelCorte = signal<Diagnostico | null>(null);
  /** Los que se están preparando y el error de cada uno, en su fila: las demás siguen activas (N16). */
  protected readonly preparando = signal<ReadonlySet<ClaveDeReporte>>(new Set());
  protected readonly errores = signal<Partial<Record<ClaveDeReporte, Diagnostico>>>({});

  /** El archivado que se vuelve a descargar, y su error, junto a su fila. */
  protected readonly redescargando = signal<number | null>(null);
  protected readonly errorDeFila = signal<{ id: number; diagnostico: Diagnostico } | null>(null);
  protected readonly historial = signal<Pagina<Exportable> | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);

  ngOnInit(): Promise<void> {
    return this.cargar();
  }

  protected async cargar(): Promise<void> {
    this.errorDelCorte.set(null);
    try {
      this.detalle.set(
        this.corteActual ? await this.corteActual.recargar() : await firstValueFrom(this.cortes.detalle(this.corte())),
      );
    } catch (error) {
      this.errorDelCorte.set(diagnosticoDe(error));
      return;
    }
    if (this.opera) {
      void this.comprobarLaPlantilla();
    }
    await this.verPagina(this.enLaDireccion.pagina, false);
  }

  /** La plantilla depende del estado de cuenta: si no se puede leer, lo dice su fila y las demás siguen. */
  private async comprobarLaPlantilla(): Promise<void> {
    try {
      const { resumen } = await firstValueFrom(this.estadoDeCuenta.vista(this.corte()));
      this.plantilla.set(faltaParaLaPlantilla(resumen));
    } catch {
      this.plantilla.set({ que: 'SIN_LEER' });
    }
  }

  /** La ruta de cada reporte y el nombre por omisión: el del archivo lo da el servidor. */
  private origen(clave: ClaveDeReporte): readonly [url: string, nombre: string] {
    const corte = this.corte();
    switch (clave) {
      case 'reporte':
        return [this.api.rutaDelReporteParaElBanco(corte), 'reporte-banco.xlsx'];
      case 'rechazados':
        return [this.api.rutaDeLosRechazadosDelBanco(corte), 'rechazados-banco.xlsx'];
      case 'pendientes':
        return [this.api.rutaDeLosPendientesDeAx(corte), 'pendientes-ax.xlsx'];
      case 'procesados':
        return [this.api.rutaDeLosProcesadosDeAx(corte), 'procesados-ax.xlsx'];
      case 'asiento':
        return [this.api.rutaDelAsientoDeCobro(corte), 'asiento-cobro.xlsx'];
      case 'plantilla':
        return [this.estadoDeCuenta.rutaDeLaPlantilla(corte), 'plantilla.xlsx'];
      case 'libro':
        return [this.estadoDeCuenta.rutaDelLibroDeCuadre(corte), 'libro-de-cuadre.xlsx'];
      case 'resumen': {
        const detalle = this.corteActual?.corte() ?? this.detalle();
        return [this.corridas.rutaDelResumen((detalle && ultimaCompletada(detalle)?.id) ?? 0), 'resumen-de-la-corrida.xlsx'];
      }
      case 'conciliado':
        return [this.api.rutaDeLoConciliado(corte), 'conciliado.xlsx'];
      case 'errores':
        return [this.api.rutaDeLosErrores(corte), 'errores.xlsx'];
    }
  }

  /**
   * Descarga un reporte sin frenar los demás. Si falla, se explica en su fila; si el servidor lo archiva, el historial se
   * vuelve a leer solo.
   */
  protected async descargar(reporte: Reporte): Promise<void> {
    const { clave } = reporte;
    if (reporte.espera || this.preparando().has(clave)) {
      return;
    }
    this.preparando.update((claves) => new Set(claves).add(clave));
    this.errores.update((errores) => ({ ...errores, [clave]: undefined }));
    try {
      await this.descargas.descargar(...this.origen(clave));
      this.avisos.exito(`Descarga lista: ${reporte.nombre}.`);
      if (clave === 'conciliado' || clave === 'errores') {
        void this.verPagina(0);
      }
    } catch (error) {
      this.errores.update((errores) => ({ ...errores, [clave]: diagnosticoDe(error) }));
    } finally {
      this.preparando.update((claves) => new Set([...claves].filter((otra) => otra !== clave)));
    }
  }

  /** «Volver a intentar» desaparece con el error: el foco pasa al botón de su fila. */
  protected reintentar(reporte: Reporte): void {
    this.elemento.nativeElement.querySelector<HTMLElement>(`[data-reporte="${reporte.clave}"]`)?.focus();
    void this.descargar(reporte);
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
      this.historial.set(await firstValueFrom(this.api.historial(this.detalle()?.bancoId ?? null, null, pagina, this.tamano())));
      this.error.set(null);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }
}
