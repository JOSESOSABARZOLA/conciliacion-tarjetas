import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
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
 * encontró y qué se ha hecho con él. Solo muestra: los datos recibidos no se modifican (AP-262). Va en el panel lateral
 * de la bandeja, junto a la lista (rediseño, plan §7).
 */
@Component({
  selector: 'conc-rastro-del-error',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [EtiquetaDeEstado, FechaPipe, FechaHoraPipe, ImportePipe],
  templateUrl: './rastro-del-error.html',
  styles: `
    :host {
      display: block;
    }
    section + section {
      margin-top: 20px;
      padding-top: 16px;
      border-top: 1px solid var(--conc-separador);
    }
    h3 {
      margin: 0 0 8px;
      font-size: 14px;
      line-height: 20px;
      font-weight: 600;
    }
    dl {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 4px 12px;
      margin: 0;
    }
    dt {
      color: var(--conc-texto-secundario);
    }
    dd {
      margin: 0;
      min-width: 0;
      overflow-wrap: anywhere;
    }
    h4 {
      margin: 12px 0 8px;
      font-size: 13px;
      line-height: 18px;
      font-weight: 600;
      color: var(--conc-texto-secundario);
    }
    .cuentas {
      display: grid;
      gap: 8px;
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .cuenta {
      padding: 12px;
      border: 1px solid var(--conc-borde);
      border-radius: var(--conc-radio-control);
    }
    .no-coincide {
      font-weight: 600;
      color: var(--conc-peligro);
    }
    ol {
      margin: 0;
      padding-left: 20px;
    }
    caption {
      caption-side: top;
      padding: 12px 0 8px;
      text-align: left;
      font-size: 13px;
      line-height: 18px;
      font-weight: 600;
      color: var(--conc-texto-secundario);
    }
  `,
})
export class RastroDelError {
  readonly rastro = input.required<RastroDeError>();

  /** Las candidatas y, en un error sin registro, las parecidas (D-T1). */
  protected readonly grupos = computed(() => [
    { titulo: 'Cuentas por cobrar candidatas', cuentas: this.rastro().candidatas },
    {
      titulo: 'Cuentas por cobrar parecidas: tienen su lote y su voucher, pero no son candidatas',
      cuentas: this.rastro().parecidas,
    },
  ]);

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
