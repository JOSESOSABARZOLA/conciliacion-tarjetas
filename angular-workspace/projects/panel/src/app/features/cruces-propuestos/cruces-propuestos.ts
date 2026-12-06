import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { CrucePropuesto, EstadoDeCrucePropuesto, Pagina } from '../../core/api/contrato';
import { CrucesPropuestosApi } from '../../core/api/cruces-propuestos-api';
import { Avisos } from '../../core/avisos/avisos';
import { diagnosticoDe } from '../../core/http/problema';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { Cargando } from '../../shared/cargando/cargando';
import { confirmar } from '../../shared/confirmacion/confirmacion';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { DatosDeLaEleccion, ElegirCandidata } from './elegir-candidata';

const TAMANO_DE_PAGINA = 50;

/** Cómo se dice en pantalla cada dato que puede no coincidir. */
const DATOS: Record<string, string> = { autorizacion: 'otra autorización', fecha: 'otra fecha' };

/**
 * Si el motor lo propone porque varias cuentas por cobrar tienen las llaves del vale y solo esta tiene su importe
 * (AP-266): todo coincide, y el vale trae autorización.
 */
function esPorImporte(cruce: CrucePropuesto): boolean {
  return cruce.noCoinciden.length === 0 && (cruce.vale.autorizacion ?? '') !== '';
}

/**
 * SCR-009: los cruces entre un vale y una cuenta por cobrar que el motor propone y una persona confirma, rechaza o
 * cambia por otra candidata (HU-020; AP-264). Nada se concilia sin esa decisión, y los datos recibidos no se modifican
 * (AP-262).
 */
@Component({
  selector: 'conc-cruces-propuestos',
  imports: [
    TarjetaDeDiagnostico,
    Cargando,
    EstadoVacio,
    EtiquetaDeEstado,
    FechaPipe,
    ImportePipe,
    RouterLink,
    MatButtonModule,
  ],
  templateUrl: './cruces-propuestos.html',
})
export class CrucesPropuestos implements OnInit {
  private readonly api = inject(CrucesPropuestosApi);
  private readonly avisos = inject(Avisos);
  private readonly sesion = inject(Sesion);
  private readonly dialogo = inject(MatDialog);

  /** El corte de la ruta {@code cortes/:corteId/cruces-propuestos}. */
  readonly corteId = input.required<string>();

  protected readonly estados: { valor: EstadoDeCrucePropuesto; nombre: string }[] = [
    { valor: 'PROPUESTO', nombre: 'Por confirmar' },
    { valor: 'CONFIRMADO', nombre: 'Confirmados' },
    { valor: 'RECHAZADO', nombre: 'Rechazados' },
  ];

  protected readonly corte = computed(() => Number(this.corteId()));
  protected readonly estado = signal<EstadoDeCrucePropuesto>('PROPUESTO');
  protected readonly pagina = signal<Pagina<CrucePropuesto> | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly noConfirmados = signal<{ matchId: number; porQue: string }[]>([]);
  protected readonly puedeOperar = signal(false);
  protected readonly trabajando = signal(false);

  /**
   * Los que se pueden confirmar de una vez: propuestos y sin otra cuenta por cobrar que revisar. Los propuestos por el
   * importe tienen otra, de otro importe: se confirman uno a uno (AP-266).
   */
  protected readonly sinOtraCandidata = computed(() =>
    (this.pagina()?.content ?? []).filter(
      (cruce) => cruce.estado === 'PROPUESTO' && cruce.candidatasAlternas === 0 && !esPorImporte(cruce),
    ),
  );

  async ngOnInit(): Promise<void> {
    this.puedeOperar.set(this.sesion.tieneRol(OPERAN));
    await this.verPagina(0);
  }

  /** Por qué el cruce espera a una persona: lo que no coincide, o la otra cuenta por cobrar de otro importe. */
  protected porQue(cruce: CrucePropuesto): string {
    if (cruce.noCoinciden.length > 0) {
      return 'En el ERP tiene ' + cruce.noCoinciden.map((dato) => DATOS[dato] ?? dato).join(' y ');
    }
    return esPorImporte(cruce)
      ? 'Otra cuenta por cobrar tiene su lote, su voucher y su autorización, con otro importe'
      : 'El vale no trae autorización';
  }

  protected async verEstado(estado: EstadoDeCrucePropuesto): Promise<void> {
    this.estado.set(estado);
    this.noConfirmados.set([]);
    await this.verPagina(0);
  }

  protected async verPagina(numero: number): Promise<void> {
    try {
      this.pagina.set(await firstValueFrom(this.api.delCorte(this.corte(), this.estado(), numero, TAMANO_DE_PAGINA)));
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  protected async confirmar(cruce: CrucePropuesto): Promise<void> {
    await this.hacer(async () => {
      await firstValueFrom(this.api.confirmar(cruce.matchId));
      this.avisos.exito(`Cruce del voucher ${cruce.vale.voucher ?? cruce.vale.transaccionId} confirmado.`);
    });
  }

  protected async elegirOtra(cruce: CrucePropuesto): Promise<void> {
    let candidatas;
    try {
      candidatas = (await firstValueFrom(this.api.candidatas(cruce.matchId))).candidatas;
    } catch (error) {
      this.error.set(diagnosticoDe(error));
      return;
    }
    const elegida = await firstValueFrom(
      this.dialogo
        .open<ElegirCandidata, DatosDeLaEleccion, number>(ElegirCandidata, { data: { cruce, candidatas }, width: '48rem' })
        .afterClosed(),
    );
    if (typeof elegida !== 'number') {
      return;
    }
    await this.hacer(async () => {
      await firstValueFrom(this.api.confirmar(cruce.matchId, elegida));
      this.avisos.exito(`Voucher ${cruce.vale.voucher ?? cruce.vale.transaccionId} cruzado con la cuenta por cobrar elegida.`);
    });
  }

  protected async rechazar(cruce: CrucePropuesto): Promise<void> {
    const respuesta = await confirmar(this.dialogo, {
      titulo: 'Rechazar el cruce propuesto',
      consecuencia:
        'El vale vuelve a la bandeja de errores y este par no se vuelve a proponer. Queda quién lo rechazó y por qué.',
      accion: 'Rechazar',
      motivo: 'Por qué no es su cuenta por cobrar',
    });
    if (!respuesta?.motivo) {
      return;
    }
    const motivo = respuesta.motivo;
    await this.hacer(async () => {
      await firstValueFrom(this.api.rechazar(cruce.matchId, motivo));
      this.avisos.exito(`Cruce del voucher ${cruce.vale.voucher ?? cruce.vale.transaccionId} rechazado.`);
    });
  }

  protected async confirmarTodos(): Promise<void> {
    const cruces = this.sinOtraCandidata();
    const respuesta = await confirmar(this.dialogo, {
      titulo: `Confirmar ${cruces.length} ${cruces.length === 1 ? 'cruce' : 'cruces'}`,
      consecuencia:
        'Cada vale queda conciliado con su cuenta por cobrar y entra en el archivo para el ERP. Queda quién los confirmó.',
      accion: 'Confirmar',
    });
    if (respuesta === null) {
      return;
    }
    await this.hacer(async () => {
      const resultado = await firstValueFrom(this.api.confirmarVarios(cruces.map((cruce) => cruce.matchId)));
      this.noConfirmados.set(resultado.rechazados.map(({ matchId, porQue }) => ({ matchId, porQue })));
      const confirmados = resultado.confirmados.length;
      this.avisos.exito(`${confirmados} ${confirmados === 1 ? 'cruce confirmado' : 'cruces confirmados'}.`);
    });
  }

  private async hacer(accion: () => Promise<void>): Promise<void> {
    this.trabajando.set(true);
    try {
      await accion();
      this.error.set(null);
      await this.verPagina(this.pagina()?.page ?? 0);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.trabajando.set(false);
    }
  }
}
