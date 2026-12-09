import { Avisos } from '../../core/avisos/avisos';
import { Cargando } from '../../shared/cargando/cargando';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { estadoLegible } from '../../shared/estado/catalogo-de-estados';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { RouterLink } from '@angular/router';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { Icono } from '../../shared/icono/icono';
import { PanelLateral } from '../../shared/panel-lateral/panel-lateral';
import { firstValueFrom } from 'rxjs';
import { ArchivosApi } from '../../core/api/archivos-api';
import { BancosApi } from '../../core/api/bancos-api';
import { ArchivoRecibido, Banco, Pagina } from '../../core/api/contrato';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { DatosDelDetalle, DetalleDeArchivo } from './detalle-de-archivo';

const TAMANO_DE_PAGINA = 25;

/**
 * SCR-003: los archivos recibidos, con filtros, su detalle, su descarga y su anulación (HU-002, HU-003). El detalle se
 * abre en el panel lateral, junto a la lista (rediseño, plan §7).
 */
@Component({
  selector: 'conc-ingesta',
  imports: [
    TarjetaDeDiagnostico,
    EtiquetaDeEstado,
    EstadoVacio,
    Cargando,
    FechaHoraPipe,
    ImportePipe,
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatSelectModule,
    Encabezado,
    Icono,
    PanelLateral,
    DetalleDeArchivo,
  ],
  templateUrl: './ingesta.html',
  styles: `
    .filtros {
      margin-bottom: 8px;
    }
    .filtros mat-form-field {
      width: 12rem;
    }
    .paginas {
      margin-top: 12px;
    }
  `,
})
export class Ingesta implements OnInit {
  private readonly archivos = inject(ArchivosApi);
  private readonly bancosApi = inject(BancosApi);
  private readonly sesion = inject(Sesion);
  private readonly avisos = inject(Avisos);

  protected readonly tipos = [
    { valor: 'LIQUIDACION', etiqueta: 'Liquidación del liquidador' },
    { valor: 'PARTIDAS_ABIERTAS_ERP', etiqueta: 'Cuentas por cobrar del ERP' },
    { valor: 'ESTADO_CUENTA', etiqueta: 'Estado de cuenta del banco receptor' },
  ];
  protected readonly estados = ['RECIBIDO', 'VALIDADO', 'RECHAZADO', 'PROCESANDO', 'PROCESADO', 'ERROR_PROCESO', 'ANULADO'];
  protected readonly filtros = new FormGroup({
    bancoId: new FormControl<number | null>(null),
    tipo: new FormControl<string | null>(null),
    estado: new FormControl<string | null>(null),
  });
  protected readonly bancos = signal<Banco[]>([]);
  protected readonly pagina = signal<Pagina<ArchivoRecibido> | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly puedeOperar = signal(false);
  /** El archivo abierto en el panel lateral, o nulo si está cerrado. */
  protected readonly detalle = signal<DatosDelDetalle | null>(null);

  constructor() {
    this.filtros.valueChanges.subscribe(() => void this.verPagina(0));
  }

  async ngOnInit(): Promise<void> {
    this.puedeOperar.set(this.sesion.tieneRol(OPERAN));
    try {
      this.bancos.set(await firstValueFrom(this.bancosApi.todos()));
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
    await this.verPagina(0);
  }

  protected nombreDelTipo(tipo: string): string {
    return this.tipos.find((opcion) => opcion.valor === tipo)?.etiqueta ?? tipo;
  }

  protected nombreDelEstado(estado: string): string {
    return estadoLegible('archivo', estado).etiqueta;
  }

  protected liquidador(archivo: ArchivoRecibido): string {
    if (archivo.bancoId === null) {
      return 'ERP (pack común)';
    }
    return this.bancos().find((banco) => banco.id === archivo.bancoId)?.nombre ?? `Liquidador ${archivo.bancoId}`;
  }

  protected async verPagina(numero: number): Promise<void> {
    const valores = this.filtros.getRawValue();
    try {
      this.pagina.set(
        await firstValueFrom(
          this.archivos.lista(
            { bancoId: valores.bancoId ?? null, tipo: valores.tipo ?? null, estado: valores.estado ?? null },
            numero,
            TAMANO_DE_PAGINA,
          ),
        ),
      );
      this.error.set(null);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  protected verDetalle(archivo: ArchivoRecibido): void {
    this.detalle.set({ archivo, liquidador: this.liquidador(archivo), puedeAnular: this.puedeOperar() });
  }

  protected cerrarDetalle(): void {
    this.detalle.set(null);
  }

  /** Se anuló desde el panel: se cierra, se avisa y la lista se vuelve a leer con el estado nuevo. */
  protected async alAnular(archivo: ArchivoRecibido): Promise<void> {
    this.detalle.set(null);
    this.avisos.exito(`${archivo.nombreOriginal} anulado.`);
    await this.verPagina(this.pagina()?.page ?? 0);
  }
}
