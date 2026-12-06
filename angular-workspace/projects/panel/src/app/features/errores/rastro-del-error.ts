import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { CuentaPorCobrarDelRastro, RastroDeError } from '../../core/api/contrato';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';

/** Cómo se dice en pantalla cada dato con que se cruza. */
const DATOS: Record<string, string> = {
  lote: 'lote',
  voucher: 'voucher',
  autorizacion: 'autorización',
  referencia: 'referencia',
  valor_total: 'valor',
  valor: 'valor',
  fecha_vale: 'fecha',
  fecha: 'fecha',
};

function enPalabras(datos: string[]): string {
  const nombres = datos.map((dato) => DATOS[dato] ?? dato.replace('_', ' '));
  return nombres.length < 2 ? nombres.join('') : `${nombres.slice(0, -1).join(', ')} y ${nombres[nombres.length - 1]}`;
}

/**
 * El rastro de un error (OPA-081; HU-040, HU-051; AP-276): de dónde viene el vale, con qué lo buscó el motor, qué
 * encontró y qué se ha hecho con él. Solo muestra: los datos recibidos no se modifican (AP-262).
 */
@Component({
  selector: 'conc-rastro-del-error',
  imports: [MatDialogModule, MatButtonModule, EtiquetaDeEstado, FechaPipe, FechaHoraPipe, ImportePipe],
  templateUrl: './rastro-del-error.html',
  styles: `
    section + section {
      margin-top: 1.5rem;
    }
    dl {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 0.25rem 1rem;
    }
    dt {
      font-weight: 600;
    }
  `,
})
export class RastroDelError {
  protected readonly rastro = inject<RastroDeError>(MAT_DIALOG_DATA);

  /** Las candidatas y, en un error sin registro, las parecidas (D-T1). */
  protected readonly grupos = [
    { titulo: 'Cuentas por cobrar candidatas', cuentas: this.rastro.candidatas },
    {
      titulo: 'Cuentas por cobrar parecidas: tienen su lote y su voucher, pero no son candidatas',
      cuentas: this.rastro.parecidas,
    },
  ];

  protected describirNivel(nivel: RastroDeError['busqueda']['niveles'][number]): string {
    return `${enPalabras(nivel.llaves)}${nivel.conConfirmacion ? ' (lo confirma una persona)' : ' (concilia solo)'}`;
  }

  protected noCoincide(cuenta: CuentaPorCobrarDelRastro): string {
    return cuenta.noCoinciden.length === 0 ? 'Nada' : enPalabras(cuenta.noCoinciden);
  }

  protected campo(campo: string | null): string {
    return campo === null ? '—' : (DATOS[campo] ?? campo.replace('_', ' '));
  }
}
