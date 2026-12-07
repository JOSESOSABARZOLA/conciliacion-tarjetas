import { Cargando } from '../../shared/cargando/cargando';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Icono } from '../../shared/icono/icono';
import { Avisos } from '../../core/avisos/avisos';
import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import {
  EstadoDeCuenta as EstadoDeCuentaDeLaApi,
  LiquidacionContraEstadoDeCuenta,
  OrigenFechaPago,
  SemaforoContraEstadoDeCuenta,
} from '../../core/api/contrato';
import { EstadoDeCuentaApi } from '../../core/api/estado-de-cuenta-api';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { AceptarConDiferencia } from './aceptar-con-diferencia';
import { RechazarCruce } from './rechazar-cruce';

/** Un color del semáforo, con lo que se ve en el filtro y cuántas liquidaciones tiene en el resumen. */
interface ColorDelSemaforo {
  codigo: SemaforoContraEstadoDeCuenta;
  clave: 'verde' | 'amarillo' | 'rojo' | 'gris';
}

/**
 * SCR-011: las liquidaciones del corte frente al estado de cuenta del banco receptor (HU-041; RIP-03; AP-226).
 * Cruzar propone; una persona confirma o rechaza cada cruce (D-3). Tolerancia cero (AP-277): el semáforo del backend dice
 * qué necesita cada liquidación, y una diferencia, aunque sea de un centavo, solo se acepta con su justificación.
 * Regla provisional hasta Q-113. Arriba, el control del corte que hace la analista: lo acreditado contra el valor a pagar de
 * las liquidaciones, con «cuadra / no cuadra»; la tabla completa suma lo de su tabla dinámica, y el libro de cuadre lo
 * lleva a Excel (AP-286). Todas las cifras son del backend: la pantalla no suma nada.
 */
@Component({
  selector: 'conc-estado-cuenta',
  imports: [
    TarjetaDeDiagnostico,
    Cargando,
    EstadoVacio,
    EtiquetaDeEstado,
    FechaPipe,
    Icono,
    ImportePipe,
    RouterLink,
    MatButtonModule,
  ],
  templateUrl: './estado-cuenta.html',
  styleUrl: './estado-cuenta.scss',
})
export class EstadoCuenta implements OnInit {
  private readonly api = inject(EstadoDeCuentaApi);
  private readonly avisos = inject(Avisos);
  private readonly sesion = inject(Sesion);
  private readonly dialogo = inject(MatDialog);

  /** El corte de la ruta {@code cortes/:corteId/estado-cuenta}. */
  readonly corteId = input.required<string>();

  protected readonly corte = computed(() => Number(this.corteId()));
  protected readonly vista = signal<EstadoDeCuentaDeLaApi | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly puedeOperar = signal(false);
  protected readonly trabajando = signal(false);
  /** Con las sumas de los vales de cada liquidación, como la tabla dinámica de la analista (AP-286). */
  protected readonly completa = signal(false);
  protected readonly rutaDelLibro = computed(() => this.api.rutaDelLibroDeCuadre(this.corte()));

  protected readonly colores: ColorDelSemaforo[] = [
    { codigo: 'AMARILLO', clave: 'amarillo' },
    { codigo: 'ROJO', clave: 'rojo' },
    { codigo: 'VERDE', clave: 'verde' },
    { codigo: 'GRIS', clave: 'gris' },
  ];
  /** De dónde sale la fecha de pago que se muestra (AP-285). */
  protected readonly origenes: Record<OrigenFechaPago, string> = {
    ESTADO_DE_CUENTA: 'estado de cuenta',
    LIQUIDADOR: 'archivo del liquidador',
  };

  /** El color que se está mirando; sin filtro, todas. */
  protected readonly filtro = signal<SemaforoContraEstadoDeCuenta | null>(null);
  protected readonly lineas = computed(() => {
    const filtro = this.filtro();
    const liquidaciones = this.vista()?.liquidaciones ?? [];
    return filtro === null ? liquidaciones : liquidaciones.filter((linea) => linea.semaforo === filtro);
  });

  async ngOnInit(): Promise<void> {
    this.puedeOperar.set(this.sesion.tieneRol(OPERAN));
    await this.cargar();
  }

  protected async cruzar(): Promise<void> {
    await this.hacer(async () => {
      const resumen = await firstValueFrom(this.api.cruzar(this.corte()));
      this.avisos.exito(
        `${resumen.propuestas} ${resumen.propuestas === 1 ? 'cruce propuesto' : 'cruces propuestos'} por confirmar.`,
      );
    });
  }

  protected async confirmar(linea: LiquidacionContraEstadoDeCuenta): Promise<void> {
    await this.hacer(async () => {
      const tratada = await firstValueFrom(this.api.confirmar(linea.cruceBancarioId as number));
      this.avisos.exito(`Liquidación ${tratada.numeroLiquidacion ?? tratada.liquidacionId} conciliada con el banco.`);
    });
  }

  protected filtrar(color: SemaforoContraEstadoDeCuenta | null): void {
    this.filtro.set(this.filtro() === color ? null : color);
  }

  protected async aceptarConDiferencia(linea: LiquidacionContraEstadoDeCuenta): Promise<void> {
    const justificacion = await firstValueFrom(
      this.dialogo
        .open<AceptarConDiferencia, LiquidacionContraEstadoDeCuenta, string>(AceptarConDiferencia, {
          width: '36rem',
          data: linea,
        })
        .afterClosed(),
    );
    if (!justificacion) {
      return;
    }
    await this.hacer(async () => {
      const tratada = await firstValueFrom(this.api.confirmar(linea.cruceBancarioId as number, justificacion));
      this.avisos.exito(
        `Liquidación ${tratada.numeroLiquidacion ?? tratada.liquidacionId} conciliada con una diferencia aceptada.`,
      );
    });
  }

  protected async rechazar(linea: LiquidacionContraEstadoDeCuenta): Promise<void> {
    const motivo = await firstValueFrom(
      this.dialogo.open<RechazarCruce, void, string>(RechazarCruce, { width: '36rem' }).afterClosed(),
    );
    if (!motivo) {
      return;
    }
    await this.hacer(async () => {
      await firstValueFrom(this.api.rechazar(linea.cruceBancarioId as number, motivo));
      this.avisos.exito(`Cruce de la liquidación ${linea.numeroLiquidacion ?? linea.liquidacionId} rechazado.`);
    });
  }

  private async hacer(accion: () => Promise<void>): Promise<void> {
    this.trabajando.set(true);
    try {
      await accion();
      this.error.set(null);
      await this.cargar();
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.trabajando.set(false);
    }
  }

  private async cargar(): Promise<void> {
    try {
      this.vista.set(await firstValueFrom(this.api.vista(this.corte())));
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }
}
