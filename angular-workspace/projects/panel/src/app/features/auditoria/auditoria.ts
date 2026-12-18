import { Cargando } from '../../shared/cargando/cargando';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { JsonPipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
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
import { aFechaDeLaApi, proveerFechas } from '../../core/fechas/fechas';
import { Paginacion } from '../../shared/paginacion/paginacion';

const TAMANO = 50;

/**
 * SCR-017: la auditoría (HU-059; AP-231). El detalle de un evento se abre en el panel lateral (rediseño, plan §7). Quién hizo qué y cuándo, con el liquidador de la fila auditada, y el detalle
 * de cada evento tal como se guardó. Solo lectura. Los eventos se filtran por su código: el catálogo de acciones aún no
 * está en el contrato.
 */
@Component({
  selector: 'conc-auditoria',
  // El selector de fecha en dd/mm/aaaa (plan de la iteración 2, 1.4), solo donde se usa.
  providers: [proveerFechas()],
  imports: [
    Paginacion,
    MatDatepickerModule,
    TarjetaDeDiagnostico,
    Cargando,
    EstadoVacio,
    FechaHoraPipe,
    JsonPipe,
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
      margin-bottom: 8px;
    }
    .filtros .eventos {
      width: 18rem;
    }
    .codigo {
      color: var(--conc-texto-secundario);
    }
    .ficha {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 4px 12px;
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
    h3 {
      margin: 20px 0 8px;
      font-size: 0.875rem;
      line-height: 1.25rem;
      font-weight: 600;
    }
    pre {
      margin: 0;
      padding: 12px;
      overflow-x: auto;
      border-radius: var(--conc-radio-control);
      background: var(--conc-fondo);
      white-space: pre-wrap;
      overflow-wrap: anywhere;
    }
  `,
})
export class Auditoria implements OnInit {
  private readonly api = inject(AuditoriaApi);
  private readonly bancosApi = inject(BancosApi);
  private readonly usuariosApi = inject(UsuariosApi);

  protected readonly bancos = signal<Banco[]>([]);
  protected readonly usuarios = signal<UsuarioNombre[]>([]);
  protected readonly pagina = signal<Pagina<EventoDeAuditoria> | null>(null);
  protected readonly detalle = signal<DetalleDeEventoDeAuditoria | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly filtros = new FormGroup({
    desde: new FormControl<Date | null>(null),
    hasta: new FormControl<Date | null>(null),
    usuarioId: new FormControl<number | null>(null),
    bancoId: new FormControl<number | null>(null),
    acciones: new FormControl('', { nonNullable: true }),
  });
  private readonly aplicados = signal<FiltrosDeAuditoria>(this.leerFiltros());

  async ngOnInit(): Promise<void> {
    try {
      const [bancos, usuarios] = await Promise.all([
        firstValueFrom(this.bancosApi.todos()),
        firstValueFrom(this.usuariosApi.nombres()),
      ]);
      this.bancos.set(bancos);
      this.usuarios.set(usuarios);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
    await this.verPagina(0);
  }

  protected nombreDelBanco(id: number | null): string {
    return this.bancos().find((banco) => banco.id === id)?.nombre ?? '—';
  }

  protected rutaDelExcel(): string {
    return this.api.rutaDelExcel(this.aplicados());
  }

  /** Las entradas del contexto, para mostrarlas como lista. */
  protected entradas(contexto: Record<string, string> | null): [string, string][] {
    return Object.entries(contexto ?? {});
  }

  protected async buscar(): Promise<void> {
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
    this.filtros.controls.acciones.setValue([...acciones].join(', '));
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

  protected async verPagina(numero: number): Promise<void> {
    try {
      this.pagina.set(await firstValueFrom(this.api.buscar(this.aplicados(), numero, TAMANO)));
      this.error.set(null);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  private leerFiltros(): FiltrosDeAuditoria {
    const valor = this.filtros.getRawValue();
    return {
      desde: aFechaDeLaApi(valor.desde),
      hasta: aFechaDeLaApi(valor.hasta),
      usuarioId: valor.usuarioId,
      bancoId: valor.bancoId,
      acciones: valor.acciones
        .split(',')
        .map((accion) => accion.trim().toUpperCase())
        .filter((accion) => accion !== ''),
    };
  }
}
