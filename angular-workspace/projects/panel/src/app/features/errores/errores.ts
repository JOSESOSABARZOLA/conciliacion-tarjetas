import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { ErrorDeConciliacion, Pagina, ResumenDeErrores } from '../../core/api/contrato';
import { CortesApi } from '../../core/api/cortes-api';
import { mensajeDeError } from '../../core/http/problema';

const TAMANO_DE_PAGINA = 50;

/** Los errores de un corte agrupados por motivo, y su bandeja (HU-036; CA-036-02). */
@Component({
  selector: 'conc-errores',
  imports: [RouterLink, MatButtonModule],
  templateUrl: './errores.html',
})
export class Errores implements OnInit {
  private readonly cortes = inject(CortesApi);

  /** El corte de la ruta {@code errores/:corteId}. */
  readonly corteId = input.required<string>();

  protected readonly corte = computed(() => Number(this.corteId()));
  protected readonly resumen = signal<ResumenDeErrores | null>(null);
  protected readonly motivo = signal<string | null>(null);
  protected readonly pagina = signal<Pagina<ErrorDeConciliacion> | null>(null);
  protected readonly error = signal<string | null>(null);

  async ngOnInit(): Promise<void> {
    try {
      this.resumen.set(await firstValueFrom(this.cortes.resumenDeErrores(this.corte())));
      await this.verPagina(null, 0);
    } catch (error) {
      this.error.set(mensajeDeError(error));
    }
  }

  protected async verPagina(motivo: string | null, numero: number): Promise<void> {
    this.motivo.set(motivo);
    try {
      this.pagina.set(await firstValueFrom(this.cortes.errores(this.corte(), motivo, numero, TAMANO_DE_PAGINA)));
    } catch (error) {
      this.error.set(mensajeDeError(error));
    }
  }
}
