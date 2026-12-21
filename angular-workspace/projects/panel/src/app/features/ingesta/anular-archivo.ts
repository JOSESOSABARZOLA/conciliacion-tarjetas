import { afterNextRender, ChangeDetectionStrategy, Component, computed, ElementRef, inject, input, output, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { firstValueFrom } from 'rxjs';
import { ArchivosApi } from '../../core/api/archivos-api';
import { diagnosticoDe } from '../../core/http/problema';
import { Alerta } from '../../shared/alerta/alerta';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { Icono } from '../../shared/icono/icono';
import { DatosDelDetalle } from './detalle-de-archivo';

/** Lo que pasa al anular un archivo de ese tipo: los mismos textos y la misma regla de siempre (AP-321; Q-65). */
export function consecuenciaDeAnular(tipo: string): string {
  return (
    `Un archivo anulado ya no se usa para nada: ${efectoDeAnular(tipo)} No se puede deshacer, pero el mismo archivo ` +
    'se puede volver a subir. No se puede anular lo que ya usó una corrida completada ni un estado de cuenta con un ' +
    'cruce bancario confirmado. Regla provisional hasta que VERIS defina quién anula.'
  );
}

/**
 * UXM-21: anular el archivo se confirma dentro de su panel lateral, sin abrir otra ventana (DESIGN.md, Ventanas). Pide el
 * motivo, como el diálogo común con justificación (UXC-10): si falla, lo explica sin perder lo escrito; mientras guarda,
 * el botón dice «Guardando…». Escape deja la confirmación, no cierra el panel; con un motivo escrito, lo avisa.
 */
@Component({
  selector: 'conc-anular-archivo',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Alerta, Icono, MatButtonModule, MatFormFieldModule, MatInputModule, ReactiveFormsModule, TarjetaDeDiagnostico],
  template: `
    <form
      role="group"
      aria-labelledby="titulo-anular-archivo"
      [formGroup]="formulario"
      (ngSubmit)="confirmar()"
      (keydown.escape)="alPulsarEscape($event)"
    >
      <h3 id="titulo-anular-archivo" class="titulo-seccion">Anular el archivo</h3>
      <conc-alerta papel="advertencia" variante="linea" titulo="No se puede deshacer" class="irreversible">{{
        consecuencia()
      }}</conc-alerta>
      <mat-form-field appearance="outline" class="campo" hideRequiredMarker>
        <mat-label>Motivo de la anulación (obligatorio)</mat-label>
        <textarea matInput formControlName="motivo" rows="3" maxlength="500"></textarea>
        <mat-hint>Queda guardado en la auditoría.</mat-hint>
        @if (motivo.touched && motivo.invalid) {
          <mat-error><conc-icono nombre="exclamacion" />Escriba el motivo: es obligatorio.</mat-error>
        }
      </mat-form-field>
      @if (sinGuardar()) {
        <p class="error-de-campo" role="alert">
          <conc-icono nombre="exclamacion" />El motivo no se ha guardado: para dejar la anulación, pulse «Cancelar».
        </p>
      }
      @if (error(); as fallo) {
        <conc-diagnostico [diagnostico]="fallo" />
      }
      <div class="acciones">
        <button mat-button type="button" [disabled]="guardando()" (click)="cancelar.emit()">Cancelar</button>
        <button mat-flat-button type="submit" class="boton-peligro" [disabled]="guardando()" [disabledInteractive]="true">
          {{ guardando() ? 'Guardando…' : 'Anular' }}
        </button>
      </div>
    </form>
  `,
  styles: `
    :host {
      display: block;
      margin-top: var(--conc-espacio-5);
      padding-top: var(--conc-espacio-4);
      border-top: var(--conc-borde-ancho) solid var(--conc-separador);
      /* Al entrar en la vista, los botones no quedan pegados al borde del panel */
      scroll-margin-bottom: var(--conc-espacio-5);
    }
    h3 {
      margin: 0 0 var(--conc-espacio-3);
    }
    .campo {
      width: 100%;
    }
    .acciones {
      justify-content: flex-end;
      margin-top: var(--conc-espacio-3);
    }
  `,
})
export class AnularArchivo {
  readonly datos = input.required<DatosDelDetalle>();
  /** Se deja sin anular: el panel vuelve a sus acciones. */
  readonly cancelar = output<void>();
  /** Se anuló: la lista cierra el panel y vuelve a leerse. */
  readonly anulado = output<void>();

  private readonly archivos = inject(ArchivosApi);
  protected readonly consecuencia = computed(() => consecuenciaDeAnular(this.datos().archivo.tipo));
  protected readonly motivo = new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(500)] });
  protected readonly formulario = new FormGroup({ motivo: this.motivo });
  protected readonly guardando = signal(false);
  protected readonly sinGuardar = signal(false);
  protected readonly error = signal<Diagnostico | null>(null);

  constructor() {
    const raiz = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
    // El foco, al campo y nunca al botón de peligro; y la confirmación entera a la vista, con sus botones
    afterNextRender(() => {
      raiz.querySelector('textarea')?.focus({ preventScroll: true });
      raiz.scrollIntoView?.({ block: 'nearest' });
    });
  }

  protected alPulsarEscape(evento: Event): void {
    evento.stopPropagation();
    if (this.guardando()) {
      return;
    }
    if (this.motivo.value.trim() === '') {
      this.cancelar.emit();
    } else {
      this.sinGuardar.set(true);
    }
  }

  protected async confirmar(): Promise<void> {
    if (this.guardando()) {
      return;
    }
    const texto = this.motivo.value.trim();
    if (this.formulario.invalid || texto === '') {
      this.motivo.setValue(texto);
      this.motivo.markAsTouched();
      return;
    }
    this.guardando.set(true);
    this.sinGuardar.set(false);
    this.error.set(null);
    try {
      await firstValueFrom(this.archivos.anular(this.datos().archivo.id, texto));
      this.anulado.emit();
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.guardando.set(false);
    }
  }
}

function efectoDeAnular(tipo: string): string {
  switch (tipo) {
    case 'LIQUIDACION':
      return (
        'sus vales y sus liquidaciones quedan anulados y sus errores, descartados; si es una entrega, también' +
        ' sus Excel.'
      );
    case 'PARTIDAS_ABIERTAS_ERP':
      return (
        'sus cuentas por cobrar dejan de estar vigentes y, si es el último reporte del ERP, no se podrá' +
        ' conciliar hasta cargar otro.'
      );
    case 'ESTADO_CUENTA':
      return 'sus movimientos quedan anulados y sus cruces bancarios propuestos, rechazados.';
    default:
      return '';
  }
}
