import { ChangeDetectionStrategy, Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { BancosApi } from '../../core/api/bancos-api';
import { Banco } from '../../core/api/contrato';
import { contextoDelCorte, CortesConocidos, tituloConLiquidador } from '../../core/marco/cortes-conocidos';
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
    <conc-encabezado [titulo]="titulo()" [contexto]="contexto()" />
    <section class="seccion" aria-labelledby="titulo-vouchers">
      <conc-transacciones-del-corte [corteId]="corte()" [marcas]="marcas()">
        <h2 conc-titulo id="titulo-vouchers" class="titulo-seccion">Vales del corte</h2>
      </conc-transacciones-del-corte>
    </section>
  `,
})
export class ValesDelCorte implements OnInit {
  readonly corteId = input.required<string>();

  private readonly corteActual = inject(CorteActual);
  private readonly cortesConocidos = inject(CortesConocidos);
  private readonly bancosApi = inject(BancosApi);
  private readonly bancos = signal<Banco[]>([]);

  protected readonly corte = computed(() => Number(this.corteId()));
  protected readonly titulo = computed(() => tituloConLiquidador('Vales', this.cortesConocidos.delCorte(this.corteId())));
  protected readonly contexto = computed(() =>
    contextoDelCorte(this.cortesConocidos.delCorte(this.corteId()), 'cada vale con su estado y su documento del ERP.'),
  );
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
