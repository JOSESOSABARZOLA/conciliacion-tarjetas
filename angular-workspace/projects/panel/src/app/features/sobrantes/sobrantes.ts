import { Cargando } from '../../shared/cargando/cargando';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { estadoLegible } from '../../shared/estado/catalogo-de-estados';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Avisos } from '../../core/avisos/avisos';
import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { FormControl } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { ChipsDeFiltro, OpcionDeFiltro } from '../../shared/chips-de-filtro/chips-de-filtro';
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
    TarjetaDeDiagnostico,
    Cargando,
    EstadoVacio,
    EtiquetaDeEstado,
    FechaPipe,
    ImportePipe,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    ChipsDeFiltro,
    Encabezado,
    Icono,
  ],
  templateUrl: './sobrantes.html',
  styles: `
    conc-chips-de-filtro {
      display: block;
      margin-bottom: 12px;
    }
    .barra-de-seleccion {
      margin: 0 0 12px;
      padding: 8px 12px;
      border-radius: 8px;
      background: var(--conc-marca-suave);
    }
    .cuantos {
      font-weight: 600;
    }
    .paginas {
      margin-top: 12px;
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
  protected readonly estado = new FormControl<string | null>(null);
  /** Los estados como chips, sin conteo: el contrato no lo trae (C6). */
  protected readonly opcionesDeEstado: OpcionDeFiltro[] = [
    { valor: '', texto: 'Todos' },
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

  protected elegirEstado(valor: string): void {
    this.estado.setValue(valor === '' ? null : valor);
  }

  async ngOnInit(): Promise<void> {
    this.puedeOperar.set(this.sesion.tieneRol(OPERAN));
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
        await firstValueFrom(this.sobrantes.lista(this.corte(), this.estado.value, numero, TAMANO_DE_PAGINA)),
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
      this.dialogo.open<DevolverSobrante, void, string>(DevolverSobrante, { width: '36rem' }).afterClosed(),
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
