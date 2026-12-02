import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { debounceTime, firstValueFrom } from 'rxjs';
import { FiltrosDeTransacciones, Pagina, TransaccionDelCorte } from '../../core/api/contrato';
import { CortesApi } from '../../core/api/cortes-api';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { DetalleDeVoucher } from './detalle-de-voucher';
import { ESTADOS_DEL_VOUCHER } from './estados-del-voucher';

/** Espera tras la última tecla de la búsqueda, para no pedir una página por letra. */
const ESPERA_DE_BUSQUEDA_MS = 300;

/**
 * SCR-006, detalle voucher a voucher: paginado en el servidor, con filtros por estado y marca, búsqueda, exportación a
 * Excel con los mismos filtros y el detalle de cada voucher (SCR-007).
 */
@Component({
  selector: 'conc-transacciones-del-corte',
  imports: [
    TarjetaDeDiagnostico,
    EstadoVacio,
    EtiquetaDeEstado,
    ImportePipe,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
  ],
  templateUrl: './transacciones-del-corte.html',
})
export class TransaccionesDelCorte {
  readonly corteId = input.required<number>();
  readonly marcas = input<string[]>([]);
  /** Cambia cuando termina una corrida: la lista se vuelve a pedir. */
  readonly version = input(0);

  private readonly cortes = inject(CortesApi);
  private readonly dialogo = inject(MatDialog);

  protected readonly estados = ESTADOS_DEL_VOUCHER;
  protected readonly ordenes = [
    { valor: 'voucher,asc', etiqueta: 'Voucher, ascendente' },
    { valor: 'voucher,desc', etiqueta: 'Voucher, descendente' },
    { valor: 'lote,asc', etiqueta: 'Lote' },
    { valor: 'liquidacion,asc', etiqueta: 'Liquidación' },
    { valor: 'valorBruto,desc', etiqueta: 'Valor, de mayor a menor' },
    { valor: 'valorBruto,asc', etiqueta: 'Valor, de menor a mayor' },
    { valor: 'estado,asc', etiqueta: 'Estado' },
  ];
  protected readonly tamanos = [50, 100, 200];
  protected readonly filtros = new FormGroup({
    estados: new FormControl<string[]>([], { nonNullable: true }),
    marca: new FormControl<string | null>(null),
    texto: new FormControl('', { nonNullable: true }),
    orden: new FormControl('voucher,asc', { nonNullable: true }),
    tamano: new FormControl(50, { nonNullable: true }),
  });
  protected readonly pagina = signal<Pagina<TransaccionDelCorte> | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);
  private readonly elegidos = signal<FiltrosDeTransacciones>({ estados: [], marca: null, texto: null });
  protected readonly exportacion = computed(() => this.cortes.rutaDeLaExportacion(this.corteId(), this.elegidos()));

  constructor() {
    this.filtros.valueChanges.pipe(debounceTime(ESPERA_DE_BUSQUEDA_MS)).subscribe(() => void this.verPagina(0));
    effect(() => {
      this.corteId();
      this.version();
      untracked(() => void this.verPagina(0));
    });
  }

  protected async verPagina(numero: number): Promise<void> {
    const valores = this.filtros.getRawValue();
    const texto = valores.texto.trim();
    const filtros: FiltrosDeTransacciones = {
      estados: valores.estados,
      marca: valores.marca,
      texto: texto === '' ? null : texto,
    };
    this.elegidos.set(filtros);
    try {
      this.pagina.set(
        await firstValueFrom(this.cortes.transacciones(this.corteId(), filtros, numero, valores.tamano, valores.orden)),
      );
      this.error.set(null);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  protected limpiar(): void {
    this.filtros.reset();
  }

  protected verDetalle(voucher: TransaccionDelCorte): void {
    this.dialogo.open(DetalleDeVoucher, { data: voucher, width: '36rem' });
  }
}
