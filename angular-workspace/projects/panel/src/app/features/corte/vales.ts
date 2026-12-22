import { ChangeDetectionStrategy, Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { BancosApi } from '../../core/api/bancos-api';
import { Banco } from '../../core/api/contrato';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { CorteActual } from './corte-actual';
import { TransaccionesDelCorte } from './transacciones-del-corte';

/**
 * La pestaña «Vales» del corte (UXS-06; UXD-20): la tabla de vales que antes iba al pie del resumen, en su propia pestaña,
 * con sus filtros en la dirección como hasta ahora.
 */
@Component({
  selector: 'conc-vales-del-corte',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Encabezado, TransaccionesDelCorte],
  template: `
    <conc-encabezado titulo="Vales" contexto="Cada vale con su estado y su documento del ERP" />
    <conc-transacciones-del-corte [corteId]="corte()" [marcas]="marcas()" />
  `,
})
export class ValesDelCorte implements OnInit {
  readonly corteId = input.required<string>();

  private readonly corteActual = inject(CorteActual);
  private readonly bancosApi = inject(BancosApi);
  private readonly bancos = signal<Banco[]>([]);

  protected readonly corte = computed(() => Number(this.corteId()));
  /** Las marcas del liquidador del corte, para el filtro por marca. */
  protected readonly marcas = computed(() => {
    const bancoId = this.corteActual.corte()?.bancoId;
    return this.bancos().find((banco) => banco.id === bancoId)?.marcas ?? [];
  });

  async ngOnInit(): Promise<void> {
    try {
      this.bancos.set(await firstValueFrom(this.bancosApi.todos()));
    } catch {
      // Sin la lista de liquidadores, el filtro por marca no se ofrece: la tabla sigue
    }
  }
}
