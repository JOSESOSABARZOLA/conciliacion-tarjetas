import { Component, inject, OnInit, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { ArchivosApi } from '../../core/api/archivos-api';
import { BancosApi } from '../../core/api/bancos-api';
import { ArchivoRecibido, Banco, Pagina } from '../../core/api/contrato';
import { mensajeDeError } from '../../core/http/problema';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { DatosDelDetalle, DetalleDeArchivo } from './detalle-de-archivo';

const TAMANO_DE_PAGINA = 25;

/** SCR-003: los archivos recibidos, con filtros, su detalle, su descarga y su anulación (HU-002, HU-003). */
@Component({
  selector: 'conc-ingesta',
  imports: [ReactiveFormsModule, RouterLink, MatButtonModule, MatFormFieldModule, MatSelectModule],
  templateUrl: './ingesta.html',
})
export class Ingesta implements OnInit {
  private readonly archivos = inject(ArchivosApi);
  private readonly bancosApi = inject(BancosApi);
  private readonly sesion = inject(Sesion);
  private readonly dialogo = inject(MatDialog);

  protected readonly tipos = [
    { valor: 'LIQUIDACION', etiqueta: 'Liquidación del liquidador' },
    { valor: 'PARTIDAS_ABIERTAS_ERP', etiqueta: 'Cuentas por cobrar del ERP' },
  ];
  protected readonly estados = ['RECIBIDO', 'VALIDADO', 'RECHAZADO', 'PROCESANDO', 'PROCESADO', 'ERROR_PROCESO', 'ANULADO'];
  protected readonly filtros = new FormGroup({
    bancoId: new FormControl<number | null>(null),
    tipo: new FormControl<string | null>(null),
    estado: new FormControl<string | null>(null),
  });
  protected readonly bancos = signal<Banco[]>([]);
  protected readonly pagina = signal<Pagina<ArchivoRecibido> | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly puedeOperar = signal(false);

  constructor() {
    this.filtros.valueChanges.subscribe(() => void this.verPagina(0));
  }

  async ngOnInit(): Promise<void> {
    this.puedeOperar.set(this.sesion.tieneRol(OPERAN));
    try {
      this.bancos.set(await firstValueFrom(this.bancosApi.todos()));
    } catch (error) {
      this.error.set(mensajeDeError(error));
    }
    await this.verPagina(0);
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
      this.error.set(mensajeDeError(error));
    }
  }

  protected async verDetalle(archivo: ArchivoRecibido): Promise<void> {
    const datos: DatosDelDetalle = {
      archivo,
      liquidador: this.liquidador(archivo),
      puedeAnular: this.puedeOperar(),
    };
    const anulado = await firstValueFrom(
      this.dialogo.open<DetalleDeArchivo, DatosDelDetalle, boolean>(DetalleDeArchivo, { data: datos, width: '44rem' })
        .afterClosed(),
    );
    if (anulado) {
      await this.verPagina(this.pagina()?.page ?? 0);
    }
  }
}
