import { Cargando } from '../../shared/cargando/cargando';
import { EstadoVacio, lineaDeFiltros } from '../../shared/estado-vacio/estado-vacio';
import { estadoLegible } from '../../shared/estado/catalogo-de-estados';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Avisos } from '../../core/avisos/avisos';
import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { OpcionDeFiltro } from '../../shared/chips-de-filtro/chips-de-filtro';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { Icono } from '../../shared/icono/icono';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { Pagina, Sobrante } from '../../core/api/contrato';
import { SobrantesApi } from '../../core/api/sobrantes-api';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { DevolverSobrante } from './devolver-sobrante';
import { contextoDelCorte, CortesConocidos, tituloConLiquidador } from '../../core/marco/cortes-conocidos';
import { Paginacion } from '../../shared/paginacion/paginacion';
import { ANCHO_DE_DIALOGO } from '../../shared/medidas/medidas';

const TAMANO_DE_PAGINA = 50;

/** Los estados del sobrante en el orden del filtro; el nombre sale del catálogo único (CUI-22). */
const ESTADOS_DEL_SOBRANTE = ['REGISTRADO', 'EXPORTADO', 'CONTABILIZADO', 'RECLAMADO', 'DEVUELTO', 'ANULADO'];

/**
 * SCR-010: los sobrantes, activos e histórico, con su verificación (VF-28) y su texto contable; derivar los
 * registrados y devolver uno a errores (HU-039, HU-040; AP-225). Exportarlos llega con la exportación.
 */
@Component({
  selector: 'conc-sobrantes',
  imports: [
    Paginacion,
    TarjetaDeDiagnostico,
    Cargando,
    EstadoVacio,
    EtiquetaDeEstado,
    FechaPipe,
    ImportePipe,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatSelectModule,
    ReactiveFormsModule,
    Encabezado,
    Icono,
  ],
  templateUrl: './sobrantes.html',
  styles: `
    .barra-de-seleccion {
      margin: 0 0 12px;
      padding: 8px 12px;
      border-radius: var(--conc-radio-control);
      background: var(--conc-marca-suave);
    }
    .cuantos {
      font-weight: 600;
    }
    .texto-contable {
      min-width: 11rem;
    }
  `,
})
export class Sobrantes implements OnInit {
  private readonly sobrantes = inject(SobrantesApi);
  private readonly avisos = inject(Avisos);
  private readonly sesion = inject(Sesion);
  private readonly dialogo = inject(MatDialog);

  /** El corte, si se llega desde uno (`?corteId=`). */
  readonly corteId = input<string | undefined>(undefined);

  protected readonly corte = computed(() => (this.corteId() ? Number(this.corteId()) : null));
  private readonly cortesConocidos = inject(CortesConocidos);
  /** Con un corte, su liquidador y sus fechas, como el prototipo (iteración 2, 1.6); sin corte, todos los sobrantes. */
  protected readonly titulo = computed(() =>
    tituloConLiquidador('Sobrantes', this.cortesConocidos.delCorte(this.corte())),
  );
  protected readonly contexto = computed(() =>
    contextoDelCorte(
      this.cortesConocidos.delCorte(this.corte()),
      'vales que el liquidador pagó pero que no tienen registro en el ERP. Se derivan a otras cuentas por pagar o ' +
        'vuelven a la bandeja de errores.',
    ),
  );
  /** El estado elegido; vacío es «Todos los estados», que la lista muestra (con `null`, `mat-select` quedaría en blanco). */
  protected readonly estado = new FormControl('', { nonNullable: true });
  /** Los estados como chips, sin conteo: el contrato no lo trae (C6). */
  protected readonly opcionesDeEstado: OpcionDeFiltro[] = [
    { valor: '', texto: 'Todos los estados' },
    ...ESTADOS_DEL_SOBRANTE.map((valor) => ({ valor, texto: estadoLegible('sobrante', valor).etiqueta })),
  ];
  protected readonly pagina = signal<Pagina<Sobrante> | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly puedeOperar = signal(false);
  protected readonly trabajando = signal(false);
  protected readonly seleccion = signal<ReadonlySet<number>>(new Set());

  constructor() {
    this.estado.valueChanges.subscribe(() => void this.verPagina(0));
  }

  /** Los filtros activos en una línea, para el vacío «sin resultados» (plan de la iteración 2, 1.2). */
  protected textoDeLosFiltros(): string | null {
    const estado = this.estado.value;
    return lineaDeFiltros(estado ? [`estado «${estadoLegible('sobrante', estado).etiqueta}»`] : []);
  }

  protected limpiarFiltros(): void {
    this.estado.setValue('');
  }

  async ngOnInit(): Promise<void> {
    this.puedeOperar.set(this.sesion.tieneRol(OPERAN));
    const corte = this.corte();
    if (corte !== null) {
      // El corte llega como parámetro de la dirección y no de la ruta: las migas no lo piden, así que lo pide la pantalla
      this.cortesConocidos.pedir(String(corte));
    }
    await this.verPagina(0);
  }


  protected verificacion(sobrante: Sobrante): string {
    const { sinCruce, sinCuentaPorCobrar, sinPropuestaDebil } = sobrante.verificacion;
    if (sinCruce && sinCuentaPorCobrar && sinPropuestaDebil) {
      return 'Sin cruce, sin cuenta por cobrar en ningún banco y sin propuesta débil';
    }
    const fallas = [
      sinCruce ? null : 'tiene un cruce',
      sinCuentaPorCobrar ? null : 'hay una cuenta por cobrar candidata',
      sinPropuestaDebil ? null : 'tiene una propuesta débil pendiente',
    ].filter((falla) => falla !== null);
    return 'Revisar: ' + fallas.join('; ');
  }

  protected async verPagina(numero: number): Promise<void> {
    this.seleccion.set(new Set());
    try {
      this.pagina.set(
        await firstValueFrom(this.sobrantes.lista(this.corte(), this.estado.value || null, numero, TAMANO_DE_PAGINA)),
      );
      this.error.set(null);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  protected elegir(sobrante: Sobrante, elegido: boolean): void {
    const nueva = new Set(this.seleccion());
    if (elegido) {
      nueva.add(sobrante.id);
    } else {
      nueva.delete(sobrante.id);
    }
    this.seleccion.set(nueva);
  }

  protected async derivar(): Promise<void> {
    this.trabajando.set(true);
    try {
      const resultado = await firstValueFrom(this.sobrantes.derivar([...this.seleccion()]));
      this.avisos.exito(
        `${resultado.derivados.length} ${resultado.derivados.length === 1 ? 'sobrante derivado' : 'sobrantes derivados'}` +
          ' a otras cuentas por pagar; se exportan con el archivo para el ERP.',
      );
      this.error.set(null);
      await this.verPagina(this.pagina()?.page ?? 0);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.trabajando.set(false);
    }
  }

  protected async devolver(sobrante: Sobrante): Promise<void> {
    const motivo = await firstValueFrom(
      this.dialogo.open<DevolverSobrante, void, string>(DevolverSobrante, { width: ANCHO_DE_DIALOGO.mediano }).afterClosed(),
    );
    if (!motivo) {
      return;
    }
    this.trabajando.set(true);
    try {
      const error = await firstValueFrom(this.sobrantes.devolver(sobrante.id, motivo));
      this.avisos.exito(`El sobrante volvió a errores como el error ${error.id}.`);
      this.error.set(null);
      await this.verPagina(this.pagina()?.page ?? 0);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.trabajando.set(false);
    }
  }
}
