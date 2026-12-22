import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { ArchivosApi } from '../../core/api/archivos-api';
import { DescargaArchivoService } from '../../core/descargas/descarga-archivo';
import { diagnosticoDe } from '../../core/http/problema';
import { BarraDeDescargas, Descarga } from '../../shared/barra-de-descargas/barra-de-descargas';
import { Diagnostico } from '../../shared/diagnostico/diagnostico';
import { consecuenciaDeAnular } from './anular-archivo';
import { DatosDelDetalle } from './detalle-de-archivo';

let siguienteId = 0;

/**
 * Las acciones del archivo recibido, al pie de su panel lateral (DESIGN.md, Paneles laterales · Anatomía; F45, AP-485):
 * la descarga del original y su anulación (provisional hasta Q-65). Son las mismas de antes, que iban al final del
 * detalle; la pantalla las pone en el hueco `[panel-acciones]`. «Anular el archivo…» pide la confirmación con `anular`, y
 * la pantalla la abre dentro del mismo panel, no en otra ventana (UXM-21).
 *
 * La consecuencia de anular la lee el lector de pantalla con el botón, y la confirmación la muestra.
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
      <button mat-stroked-button type="button" class="anular" [attr.aria-describedby]="idDeLaConsecuencia" (click)="anular.emit()">
        Anular el archivo…
      </button>
      <span [id]="idDeLaConsecuencia" class="solo-lector">{{ consecuencia() }}</span>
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
  /** Se pide anular: la pantalla abre la confirmación en el panel. */
  readonly anular = output<void>();
  private readonly archivos = inject(ArchivosApi);
  private readonly descargasApi = inject(DescargaArchivoService);
  protected readonly idDeLaConsecuencia = `consecuencia-de-anular-${++siguienteId}`;

  /** La descarga del original con su nombre y su error explicado (UXA-21; AP-057 §5.1). */
  protected readonly descargas = computed<Descarga[]>(() => [
    { clave: 'original', texto: 'Descargar el original', formato: extension(this.datos().archivo.nombreOriginal) },
  ]);
  protected readonly preparando = signal<string | null>(null);
  protected readonly errorDeDescarga = signal<Diagnostico | null>(null);

  protected readonly consecuencia = computed(() => consecuenciaDeAnular(this.datos().archivo.tipo));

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
}

/** El formato del archivo por su extensión, para el botón de descarga: «XLSX», «ZIP». */
function extension(nombre: string): string {
  const partes = nombre.split('.');
  return partes.length > 1 ? (partes.at(-1) as string).toUpperCase() : 'archivo';
}
