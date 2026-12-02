import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { firstValueFrom } from 'rxjs';
import { ArchivosApi } from '../../core/api/archivos-api';
import { BancosApi } from '../../core/api/bancos-api';
import { ArchivoCargado, ArchivoNoProcesado, Banco, TipoDeArchivo } from '../../core/api/contrato';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';

/** La carga manual de archivos (HU-003): se valida en la misma petición. */
@Component({
  selector: 'conc-carga',
  imports: [
    TarjetaDeDiagnostico,
    EtiquetaDeEstado,
    FechaHoraPipe,
    ImportePipe,
    ReactiveFormsModule,
    MatCardModule,
    MatFormFieldModule,
    MatSelectModule,
    MatButtonModule,
  ],
  templateUrl: './carga.html',
})
export class Carga implements OnInit {
  private readonly archivos = inject(ArchivosApi);
  private readonly bancosApi = inject(BancosApi);

  protected readonly tipos: { valor: TipoDeArchivo; etiqueta: string }[] = [
    { valor: 'LIQUIDACION', etiqueta: 'Liquidación del liquidador (ZIP o Excel)' },
    { valor: 'PARTIDAS_ABIERTAS_ERP', etiqueta: 'Reporte de cuentas por cobrar del ERP' },
    { valor: 'ESTADO_CUENTA', etiqueta: 'Estado de cuenta del banco receptor (provisional)' },
  ];
  protected readonly tipo = new FormControl<TipoDeArchivo>('LIQUIDACION', { nonNullable: true });
  protected readonly banco = new FormControl<number | null>(null);
  /** El formulario reactivo: sin él, el envío sería el nativo del navegador y recargaría la página. */
  protected readonly formulario = new FormGroup({ tipo: this.tipo, banco: this.banco });
  protected readonly bancos = signal<Banco[]>([]);
  protected readonly archivo = signal<File | null>(null);
  protected readonly cargado = signal<ArchivoCargado | null>(null);
  protected readonly noProcesado = signal<ArchivoNoProcesado | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly enviando = signal(false);

  async ngOnInit(): Promise<void> {
    try {
      const bancos = await firstValueFrom(this.bancosApi.todos());
      this.bancos.set(bancos);
      this.banco.setValue(bancos.find((banco) => banco.codigo === 'diners')?.id ?? bancos[0]?.id ?? null);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  protected elegir(evento: Event): void {
    const entrada = evento.target as HTMLInputElement;
    this.archivo.set(entrada.files?.item(0) ?? null);
  }

  constructor() {
    this.tipo.valueChanges.subscribe((tipo) => {
      const opciones = this.bancosDelTipo();
      if (!opciones.some((banco) => banco.id === this.banco.value)) {
        const preferido = tipo === 'ESTADO_CUENTA' ? 'pichincha' : 'diners';
        this.banco.setValue(opciones.find((banco) => banco.codigo === preferido)?.id ?? opciones[0]?.id ?? null);
      }
    });
  }

  protected necesitaBanco(): boolean {
    return this.tipo.value !== 'PARTIDAS_ABIERTAS_ERP';
  }

  /** El estado de cuenta llega con su banco receptor (AP-226); la liquidación, con su liquidador. */
  protected bancosDelTipo(): Banco[] {
    return this.tipo.value === 'ESTADO_CUENTA'
      ? this.bancos().filter((banco) => banco.esReceptor)
      : this.bancos().filter((banco) => banco.esAdquirente);
  }

  protected async cargar(): Promise<void> {
    const archivo = this.archivo();
    if (!archivo) {
      this.error.set({ quePaso: 'Elija un archivo.', porQue: null, queHacer: null, detalles: [] });
      return;
    }
    this.enviando.set(true);
    this.error.set(null);
    this.cargado.set(null);
    this.noProcesado.set(null);
    try {
      const resultado = await firstValueFrom(
        this.archivos.cargar(archivo, this.tipo.value, this.necesitaBanco() ? this.banco.value : null),
      );
      if (resultado.estado === 'DUPLICADO' || resultado.estado === 'RECHAZADO') {
        this.noProcesado.set(resultado as ArchivoNoProcesado);
      } else {
        this.cargado.set(resultado as ArchivoCargado);
      }
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.enviando.set(false);
    }
  }
}
