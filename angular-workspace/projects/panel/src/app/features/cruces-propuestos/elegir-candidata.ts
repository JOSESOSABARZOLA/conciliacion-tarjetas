import { afterNextRender, Component, ElementRef, inject, Injector, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { firstValueFrom, Observable } from 'rxjs';
import { CandidataDeCruce, CrucePropuesto } from '../../core/api/contrato';
import { diagnosticoDe } from '../../core/http/problema';
import { Cargando } from '../../shared/cargando/cargando';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Dialogo } from '../../shared/dialogo/dialogo';

/** Lo que recibe el diálogo: el cruce y cómo pedir sus candidatas, que se cargan ya con la ventana abierta. */
export interface DatosDeLaEleccion {
  cruce: CrucePropuesto;
  candidatas: () => Observable<{ candidatas: CandidataDeCruce[] }>;
}

/**
 * Elegir con qué cuenta por cobrar se cruza un vale, entre la propuesta y sus candidatas alternas (CA-020-03). Devuelve
 * el id de la cuenta por cobrar elegida.
 *
 * La ventana se abre enseguida y carga dentro (F7 de la fase 04, AP-476; DESIGN.md, Ventanas · Carga y Error): mientras
 * llegan, el esqueleto de la tabla y «Cruzar con la elegida» sin responder; si fallan, el diagnóstico aquí, con «Volver a
 * intentar», y no en la página de detrás.
 */
@Component({
  selector: 'conc-elegir-candidata',
  imports: [Dialogo, MatButtonModule, FechaPipe, ImportePipe, Cargando, TarjetaDeDiagnostico],
  template: `
    <conc-dialogo #marco titulo="Elegir la cuenta por cobrar">
      <p>
        Vale {{ datos.cruce.vale.voucher ?? '—' }} del lote {{ datos.cruce.vale.lote ?? '—' }}, del
        {{ datos.cruce.vale.fecha | fecha }}, por {{ datos.cruce.vale.valor | importe }}, con la autorización
        {{ datos.cruce.vale.autorizacion ?? '—' }}.
      </p>
      <p>Todas tienen su lote, su número de vale y su valor. El vale y la cuenta por cobrar no se modifican.</p>
      @if (candidatas(); as lista) {
        <table class="tabla">
          <caption>Cuentas por cobrar que se pueden cruzar con el vale</caption>
          <thead>
            <tr>
              <th scope="col">Elegir</th>
              <th scope="col">Asiento</th>
              <th scope="col">Fecha</th>
              <th scope="col">Autorización</th>
              <th scope="col">No coincide</th>
            </tr>
          </thead>
          <tbody>
            @for (candidata of lista; track candidata.cuentaPorCobrar.partidaId) {
              <tr>
                <td>
                  <input
                    type="radio"
                    name="candidata"
                    [attr.aria-label]="'Elegir el asiento ' + (candidata.cuentaPorCobrar.asiento ?? candidata.cuentaPorCobrar.partidaId)"
                    [checked]="elegida() === candidata.cuentaPorCobrar.partidaId"
                    (change)="elegida.set(candidata.cuentaPorCobrar.partidaId)"
                  />
                </td>
                <td>
                  {{ candidata.cuentaPorCobrar.asiento ?? '—' }}
                  @if (candidata.propuesta) {
                    <span>(la propuesta)</span>
                  }
                </td>
                <td>{{ candidata.cuentaPorCobrar.fecha | fecha }}</td>
                <td>{{ candidata.cuentaPorCobrar.autorizacion ?? '—' }}</td>
                <td>{{ candidata.noCoinciden.length === 0 ? 'Nada' : candidata.noCoinciden.join(', ') }}</td>
              </tr>
            }
          </tbody>
        </table>
      } @else if (fallo(); as diagnostico) {
        <conc-diagnostico [diagnostico]="diagnostico" [reintentable]="true" (reintentar)="cargar()" />
      } @else {
        <conc-cargando forma="tabla" [lineas]="3" texto="Cargando las cuentas por cobrar que se pueden cruzar" />
      }
      <ng-container ngProjectAs="[dialogo-acciones]">
        <button mat-button type="button" (click)="marco.pedirCierre()">Cancelar</button>
        <button mat-flat-button type="button" [disabled]="candidatas() === null" (click)="cruzar()">Cruzar con la elegida</button>
      </ng-container>
    </conc-dialogo>
  `,
})
export class ElegirCandidata {
  private readonly dialogo = inject<MatDialogRef<ElegirCandidata, number>>(MatDialogRef);
  protected readonly datos = inject<DatosDeLaEleccion>(MAT_DIALOG_DATA);

  private readonly raiz = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);

  /** Empieza en la propuesta: elegir es cambiarla. */
  protected readonly elegida = signal(this.datos.cruce.cuentaPorCobrar.partidaId);
  protected readonly candidatas = signal<CandidataDeCruce[] | null>(null);
  protected readonly fallo = signal<Diagnostico | null>(null);

  constructor() {
    void this.cargar();
  }

  protected async cargar(): Promise<void> {
    this.fallo.set(null);
    try {
      this.candidatas.set((await firstValueFrom(this.datos.candidatas())).candidatas);
      // Al abrirse sin datos, el foco fue a «Cancelar»: al llegar, pasa a la opción elegida, como si hubieran estado
      afterNextRender(
        () => {
          const activo = document.activeElement;
          const ventana = this.raiz.nativeElement;
          if (!(activo instanceof HTMLElement) || !ventana.contains(activo) || activo.closest('.acciones')) {
            ventana.querySelector<HTMLElement>('input[type="radio"]:checked')?.focus();
          }
        },
        { injector: this.injector },
      );
    } catch (error) {
      this.fallo.set(diagnosticoDe(error));
    }
  }

  protected cruzar(): void {
    if (this.candidatas() !== null) {
      this.dialogo.close(this.elegida());
    }
  }
}
