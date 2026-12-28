import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { RouterLink } from '@angular/router';
import { of, startWith, switchMap } from 'rxjs';
import { OpcionesDeExportacion, VistaPreviaDeExportacion } from '../../core/api/contrato';
import { Icono } from '../../shared/icono/icono';

/**
 * Las reglas del archivo por su nombre, y no por su código (UXC-36; UXI-11). Son las que comprueba el servidor antes de
 * generar; una que no esté aquí sale con el detalle que manda el servidor y, si no lo trae, con su código (M14).
 */
const NOMBRES_DE_LAS_REGLAS: Record<string, string> = {
  PLANTILLA: 'la plantilla es la de cuentas por cobrar',
  CORTE_ABIERTO: 'el corte está abierto',
  SIN_CORRIDA_EN_CURSO: 'ninguna corrida en curso en el corte',
  CORRIDA_COMPLETADA: 'el corte está conciliado desde su última preparación',
  BANCO_LISTO: 'el estado de cuenta está decidido',
  CORRIDA_CUADRA: 'la última corrida cuadra al centavo',
  ERRORES_ABIERTOS: 'sin errores abiertos, o se exporta solo lo conciliado',
  HAY_QUE_EXPORTAR: 'hay vales conciliados por exportar',
  ARCHIVO_VALIDO: 'el archivo cumple su formato',
  LINEAS_COMPLETAS: 'todas las líneas llevan su cuenta, su valor y su documento',
};

function textoDeLaRegla({ regla, ok, detalle }: VistaPreviaDeExportacion['validaciones'][number]): string {
  const nombre = NOMBRES_DE_LAS_REGLAS[regla];
  if (!nombre) {
    return detalle?.trim() || regla;
  }
  return ok || !detalle?.trim() ? nombre : `${nombre} — ${detalle}`;
}

/**
 * «Antes de generar» (UXS-12; N11): primero lo que hay que decidir, con su casilla en la misma línea; después lo que no
 * se cumple y los avisos; al final, en una línea, lo que se cumple. Sin la casilla, se consulta.
 */
@Component({
  selector: 'conc-antes-de-generar',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icono, MatCheckboxModule, ReactiveFormsModule, RouterLink],
  template: `
    <ul class="condiciones">
      @if (opciones().erroresPendientes > 0) {
        <li [class]="parcial() ? 'aviso' : 'no-cumple'">
          <conc-icono [nombre]="parcial() ? 'alerta' : 'cruz'" />
          <div>
            <strong>{{ parcial() ? 'Aviso:' : casilla() ? 'Decidir:' : 'No cumple:' }}</strong>
            {{ errores() }}{{ parcial() ? '; no entran en el archivo' : '' }}
            <a [routerLink]="['/cortes', corteId(), 'errores']" (click)="salir.emit()">Ver los errores</a>
            @if (casilla(); as control) {
              <mat-checkbox [formControl]="control">Exportar solo lo conciliado</mat-checkbox>
            }
          </div>
        </li>
      }
      @for (regla of noCumplen(); track $index) {
        <li class="no-cumple">
          <conc-icono nombre="cruz" />
          <div><strong>No cumple:</strong> {{ regla }}</div>
        </li>
      }
      @if (opciones().debilesPendientes > 0) {
        <li class="aviso">
          <conc-icono nombre="alerta" />
          <div>
            <strong>Aviso:</strong> {{ debiles() }}; no entran en el archivo
            <a [routerLink]="['/cortes', corteId(), 'cruces']" (click)="salir.emit()">Confirmar los cruces</a>
          </div>
        </li>
      }
      @if (cumplen().length > 0) {
        <li class="cumple">
          <conc-icono nombre="verificacion" />
          <details>
            <summary><strong>Cumple:</strong> {{ cumplen().length === 1 ? '1 regla' : cumplen().length + ' reglas' }}</summary>
            <ul>
              @for (regla of cumplen(); track $index) {
                <li>{{ regla }}</li>
              }
            </ul>
          </details>
        </li>
      }
    </ul>
    @if (!vista()) {
      <p class="ayuda">{{ casilla() ? 'Las demás reglas se comprueban al elegir la fecha contable.' : 'Las demás reglas se comprueban al generar el archivo.' }}</p>
    }
  `,
  styles: `
    /* Cada condición con su icono y su texto: el color nunca va solo */
    .condiciones {
      display: grid;
      gap: var(--conc-espacio-2);
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .condiciones > li {
      display: flex;
      align-items: flex-start;
      gap: var(--conc-espacio-2);
      padding: var(--conc-espacio-2) var(--conc-espacio-3);
      border-radius: var(--conc-radio-control);
    }
    mat-checkbox {
      display: block;
    }
    summary {
      cursor: pointer;
    }
    details ul {
      margin: var(--conc-espacio-2) 0 0;
      padding-left: var(--conc-espacio-4);
    }
    .cumple {
      color: var(--conc-exito);
      background: var(--conc-exito-contenedor);
    }
    .no-cumple {
      color: var(--conc-peligro);
      background: var(--conc-peligro-contenedor);
    }
    .aviso {
      color: var(--conc-advertencia);
      background: var(--conc-advertencia-contenedor);
    }
    .ayuda {
      margin: var(--conc-espacio-2) 0 0;
      font: var(--conc-tipo-ayuda);
      color: var(--conc-texto-secundario);
    }
  `,
})
export class AntesDeGenerar {
  readonly corteId = input.required<number>();
  readonly opciones = input.required<OpcionesDeExportacion>();
  readonly vista = input<VistaPreviaDeExportacion | null>(null);
  /** «Exportar solo lo conciliado»: sin ella no se decide, solo se consulta. */
  readonly casilla = input<FormControl<boolean> | null>(null);
  /** Se siguió un enlace a otra pantalla: la ventana se cierra. */
  readonly salir = output<void>();

  protected readonly parcial = toSignal(
    toObservable(this.casilla).pipe(switchMap((control) => (control ? control.valueChanges.pipe(startWith(control.value)) : of(false)))),
    { initialValue: false },
  );
  protected readonly errores = computed(() => {
    const cuantos = this.opciones().erroresPendientes;
    return cuantos === 1 ? '1 error abierto' : `${cuantos} errores abiertos`;
  });
  protected readonly debiles = computed(() => {
    const cuantos = this.opciones().debilesPendientes;
    return `${cuantos} ${cuantos === 1 ? 'cruce débil sin confirmar' : 'cruces débiles sin confirmar'}`;
  });
  protected readonly noCumplen = computed(() =>
    (this.vista()?.validaciones ?? [])
      // Los errores abiertos ya están arriba, con su casilla
      .filter((una) => !una.ok && !(una.regla === 'ERRORES_ABIERTOS' && this.opciones().erroresPendientes > 0 && !this.parcial()))
      .map(textoDeLaRegla),
  );
  protected readonly cumplen = computed(() => [
    ...(this.opciones().erroresPendientes === 0 ? ['el corte no tiene errores abiertos'] : []),
    ...(this.opciones().debilesPendientes === 0 ? ['no quedan cruces débiles por confirmar'] : []),
    ...(this.vista()?.validaciones ?? []).filter((una) => una.ok && una.regla !== 'ERRORES_ABIERTOS').map(textoDeLaRegla),
  ]);
}
