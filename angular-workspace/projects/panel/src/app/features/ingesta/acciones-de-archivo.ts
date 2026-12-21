import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom } from 'rxjs';
import { ArchivosApi } from '../../core/api/archivos-api';
import { DescargaArchivoService } from '../../core/descargas/descarga-archivo';
import { diagnosticoDe } from '../../core/http/problema';
import { BarraDeDescargas, Descarga } from '../../shared/barra-de-descargas/barra-de-descargas';
import { Diagnostico } from '../../shared/diagnostico/diagnostico';
import { justificar } from '../../shared/dialogo-con-justificacion/dialogo-con-justificacion';
import { DatosDelDetalle } from './detalle-de-archivo';

let siguienteId = 0;

/**
 * Las acciones del archivo recibido, al pie de su panel lateral (DESIGN.md, Paneles laterales · Anatomía; F45, AP-485):
 * la descarga del original y su anulación (provisional hasta Q-65). Son las mismas de antes, que iban al final del
 * detalle; la pantalla las pone en el hueco `[panel-acciones]`. Al anular, avisa a la lista con `anulado`.
 *
 * La consecuencia de anular la lee el lector de pantalla con el botón, y la ventana la muestra antes de confirmar.
 */
@Component({
  selector: 'conc-acciones-de-archivo',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatButtonModule, BarraDeDescargas],
  template: `
    <conc-barra-de-descargas
      etiqueta="Descargar el archivo"
      [descargas]="descargas()"
      [preparando]="preparando()"
      [error]="errorDeDescarga()"
      (descargar)="descargarElOriginal()"
    />
    @if (sePuedeAnular()) {
      <!-- Quién anula sigue por definir (Q-65). -->
      <button mat-stroked-button type="button" [attr.aria-describedby]="idDeLaConsecuencia" (click)="anular()">
        Anular el archivo…
      </button>
      <span [id]="idDeLaConsecuencia" class="solo-lector">{{ consecuenciaDeAnular() }}</span>
    }
  `,
  styles: `
    :host {
      display: flex;
      flex-wrap: wrap;
      align-items: flex-start;
      justify-content: flex-end;
      gap: var(--conc-espacio-2);
      width: 100%;
    }
  `,
})
export class AccionesDeArchivo {
  readonly datos = input.required<DatosDelDetalle>();
  /** Se anuló el archivo: la lista cierra el detalle y vuelve a leerse. */
  readonly anulado = output<void>();
  private readonly archivos = inject(ArchivosApi);
  private readonly descargasApi = inject(DescargaArchivoService);
  private readonly dialogo = inject(MatDialog);
  protected readonly idDeLaConsecuencia = `consecuencia-de-anular-${++siguienteId}`;

  /** La descarga del original con su nombre y su error explicado (UXA-21; AP-057 §5.1). */
  protected readonly descargas = computed<Descarga[]>(() => [
    { clave: 'original', texto: 'Descargar el original', formato: extension(this.datos().archivo.nombreOriginal) },
  ]);
  protected readonly preparando = signal<string | null>(null);
  protected readonly errorDeDescarga = signal<Diagnostico | null>(null);

  protected readonly efectoDeAnular = computed(() => efectoDeAnular(this.datos().archivo.tipo));

  /** Lo que dice el diálogo al anular: los mismos textos y la misma regla de hoy (AP-321; Q-65). */
  protected readonly consecuenciaDeAnular = computed(
    () =>
      `Un archivo anulado ya no se usa para nada: ${this.efectoDeAnular()} No se puede deshacer, pero el mismo archivo ` +
      'se puede volver a subir. No se puede anular lo que ya usó una corrida completada ni un estado de cuenta con un ' +
      'cruce bancario confirmado. Regla provisional hasta que VERIS defina quién anula.',
  );

  constructor() {
    // Cada archivo que se abre en el panel empieza sin el error de una descarga anterior
    effect(() => {
      this.datos();
      untracked(() => this.errorDeDescarga.set(null));
    });
  }

  protected async descargarElOriginal(): Promise<void> {
    const archivo = this.datos().archivo;
    this.preparando.set('original');
    this.errorDeDescarga.set(null);
    try {
      await this.descargasApi.descargar(this.archivos.contenido(archivo.id), archivo.nombreOriginal);
    } catch (error) {
      this.errorDeDescarga.set(diagnosticoDe(error));
    } finally {
      this.preparando.set(null);
    }
  }

  protected sePuedeAnular(): boolean {
    return this.datos().puedeAnular && this.datos().archivo.estado !== 'ANULADO';
  }

  /** Anular con el diálogo común con justificación (UXC-10): pide el motivo y explica un error sin perderlo. */
  protected async anular(): Promise<void> {
    const archivo = this.datos().archivo;
    const motivo = await justificar(this.dialogo, {
      titulo: 'Anular el archivo',
      sobretitulo: `${archivo.nombreOriginal} · ${this.datos().tipo}`,
      consecuencia: this.consecuenciaDeAnular(),
      accion: 'Anular',
      destructiva: true,
      irreversible: true,
      etiqueta: 'Motivo de la anulación',
      guardar: async (texto) => {
        try {
          await firstValueFrom(this.archivos.anular(archivo.id, texto));
        } catch (error) {
          throw diagnosticoDe(error);
        }
      },
    });
    if (motivo !== null) {
      this.anulado.emit();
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

/** El formato del archivo por su extensión, para el botón de descarga: «XLSX», «ZIP». */
function extension(nombre: string): string {
  const partes = nombre.split('.');
  return partes.length > 1 ? (partes.at(-1) as string).toUpperCase() : 'archivo';
}
