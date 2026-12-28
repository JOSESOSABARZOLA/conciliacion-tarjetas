import { afterNextRender, Component, ElementRef, inject, Injector, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatRadioModule } from '@angular/material/radio';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { firstValueFrom, Observable } from 'rxjs';
import { CandidataDeCruce, CrucePropuesto } from '../../core/api/contrato';
import { diagnosticoDe } from '../../core/http/problema';
import { Cargando } from '../../shared/cargando/cargando';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { datosEnPalabras } from '../../shared/formato/datos-del-cruce';
import { formatearImporte } from '../../shared/formato/formatos';
import { Icono } from '../../shared/icono/icono';
import { Dialogo } from '../../shared/dialogo/dialogo';

/** Lo que recibe el diálogo: el cruce y cómo pedir sus candidatas, que se cargan ya con la ventana abierta. */
export interface DatosDeLaEleccion {
  cruce: CrucePropuesto;
  candidatas: () => Observable<{ candidatas: CandidataDeCruce[] }>;
  /** Cruza con la elegida; si falla, rechaza con el diagnóstico y la ventana lo muestra. */
  cruzar: (partidaId: number) => Promise<void>;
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
  imports: [Dialogo, MatButtonModule, MatRadioModule, FechaPipe, Cargando, TarjetaDeDiagnostico, Icono],
  template: `
    <conc-dialogo #marco titulo="Elegir la cuenta por cobrar" [sobretitulo]="sobretitulo" [ocupado]="cruzando()" [error]="errorAlCruzar()">
      <p>
        El vale es del {{ datos.cruce.vale.fecha | fecha }} y tiene la autorización {{ datos.cruce.vale.autorizacion ?? '—' }}.
      </p>
      <p>Todas tienen su lote, su número de vale y su valor. El vale y la cuenta por cobrar no se modifican.</p>
      @if (candidatas(); as lista) {
        <!-- Con las reglas de tabla financiera, como pide su patrón (DESIGN.md, Modales amplios; F43, AP-485) -->
        <div class="caja-tabla">
        <table class="tabla tabla--financiera">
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
              @let id = candidata.cuentaPorCobrar.partidaId;
              <!-- Toda la fila elige (F6, AP-476); con el teclado, el radio, que es lo que recibe el foco -->
              <tr class="eligible" [class.elegida]="elegida() === id" (click)="elegida.set(id)">
                <td>
                  <mat-radio-button
                    name="candidata"
                    [aria-label]="'Elegir el asiento ' + (candidata.cuentaPorCobrar.asiento ?? id)"
                    [checked]="elegida() === id"
                    (change)="elegida.set(id)"
                  />
                </td>
                <td>
                  <span class="mono">{{ candidata.cuentaPorCobrar.asiento ?? '—' }}</span>
                  @if (candidata.propuesta) {
                    <span> (la propuesta)</span>
                  }
                </td>
                <td>{{ candidata.cuentaPorCobrar.fecha | fecha }}</td>
                <td class="mono">{{ candidata.cuentaPorCobrar.autorizacion ?? '—' }}</td>
                @if (candidata.noCoinciden.length === 0) {
                  <td class="coincide"><conc-icono nombre="verificacion" />Coincide en todo</td>
                } @else {
                  <td class="no-coincide"><conc-icono nombre="exclamacion" />{{ enPalabras(candidata.noCoinciden) }}</td>
                }
              </tr>
            }
          </tbody>
        </table>
        </div>
      } @else if (fallo(); as diagnostico) {
        <conc-diagnostico [diagnostico]="diagnostico" [reintentable]="true" (reintentar)="cargar()" />
      } @else {
        <conc-cargando forma="tabla" [lineas]="3" texto="Cargando las cuentas por cobrar que se pueden cruzar" />
        <p id="por-que-no-cruzar" class="solo-lector">«Cruzar con la elegida» responde cuando lleguen las cuentas por cobrar.</p>
      }
      <!-- Mientras cargan, «Cruzar» dice por qué no responde; si fallan, no se ofrece: la acción es «Volver a intentar»
           (DESIGN.md, Buttons y Formularios; F44, AP-485) -->
      <ng-container ngProjectAs="[dialogo-acciones]">
        <button mat-button type="button" [disabled]="cruzando()" (click)="marco.pedirCierre()">Cancelar</button>
        @if (!fallo()) {
          <button
            mat-flat-button
            type="button"
            [disabled]="candidatas() === null || cruzando()"
            [disabledInteractive]="true"
            [attr.aria-describedby]="candidatas() === null ? 'por-que-no-cruzar' : null"
            (click)="cruzar()"
          >
            {{ cruzando() ? 'Cruzando…' : 'Cruzar con la elegida' }}
          </button>
        }
      </ng-container>
    </conc-dialogo>
  `,
  styles: `
    .eligible {
      cursor: pointer;
    }
    /* Lo que no coincide, como en la tarjeta del cruce: en palabras, en Peligro y con icono (F6, AP-476) */
    .no-coincide {
      color: var(--conc-peligro);
      font-weight: var(--conc-peso-semi);
    }
    .no-coincide conc-icono,
    .coincide conc-icono {
      margin-right: var(--conc-espacio-1);
    }
    .coincide {
      color: var(--conc-exito);
    }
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
  protected readonly cruzando = signal(false);
  /** Lo que falló al cruzar: la ventana sigue abierta con la elección (N12). */
  protected readonly errorAlCruzar = signal<Diagnostico | null>(null);
  /** El vale, en el encabezado: sobre qué se elige (F8, AP-476). */
  protected readonly sobretitulo =
    `Vale ${this.datos.cruce.vale.voucher ?? '—'} · ${formatearImporte(this.datos.cruce.vale.valor)} · lote ` +
    (this.datos.cruce.vale.lote ?? '—');
  protected readonly enPalabras = datosEnPalabras;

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

  protected async cruzar(): Promise<void> {
    if (this.candidatas() === null || this.cruzando()) {
      return;
    }
    const elegida = this.elegida();
    this.cruzando.set(true);
    this.errorAlCruzar.set(null);
    try {
      await this.datos.cruzar(elegida);
      this.dialogo.close(elegida);
    } catch (error) {
      this.errorAlCruzar.set(error as Diagnostico);
      this.cruzando.set(false);
    }
  }
}
