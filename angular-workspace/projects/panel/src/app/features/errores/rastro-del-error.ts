import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { ComparacionConAx, CuentaPorCobrarDelRastro, RastroDeError } from '../../core/api/contrato';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { datoEnPalabras, datosEnPalabras } from '../../shared/formato/datos-del-cruce';
import { formatearFecha, formatearImporte } from '../../shared/formato/formatos';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { ImportesLegiblesPipe } from '../../shared/formato/importes-legibles-pipe';
import { Icono } from '../../shared/icono/icono';

type DatosComparados = ComparacionConAx['vale'];

/**
 * El rastro de un error (OPA-081; HU-040, HU-051; AP-276): de dónde viene el vale, con qué lo buscó el motor, qué
 * encontró y qué se ha hecho con él. Solo muestra: los datos recibidos no se modifican (AP-262). Va en el panel lateral
 * de la bandeja, junto a la lista (rediseño, plan §7).
 */
@Component({
  selector: 'conc-rastro-del-error',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icono, ImportesLegiblesPipe, EtiquetaDeEstado, FechaPipe, FechaHoraPipe, ImportePipe],
  templateUrl: './rastro-del-error.html',
  styles: `
    :host {
      display: block;
    }
    section + section {
      margin-top: var(--conc-espacio-5);
      padding-top: var(--conc-espacio-4);
      border-top: 1px solid var(--conc-separador);
    }
    h3 {
      margin: 0 0 var(--conc-espacio-2);
      font-size: var(--conc-tamano-cuerpo);
      line-height: var(--conc-interlinea-cuerpo);
      font-weight: var(--conc-peso-semi);
    }
    dl {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: var(--conc-espacio-1) var(--conc-espacio-3);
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
      margin: var(--conc-espacio-3) 0 var(--conc-espacio-2);
      font-size: var(--conc-tamano-ayuda);
      line-height: var(--conc-interlinea-ayuda);
      font-weight: var(--conc-peso-semi);
      color: var(--conc-texto-secundario);
    }
    .cuentas {
      display: grid;
      gap: var(--conc-espacio-2);
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .cuenta {
      padding: var(--conc-espacio-3);
      border: 1px solid var(--conc-borde);
      border-radius: var(--conc-radio-control);
    }
    section > p {
      margin: 0 0 var(--conc-espacio-2);
    }
    .comparacion th[scope='row'] {
      text-align: left;
      font-weight: var(--conc-peso-semi);
    }
    .comparacion th,
    .comparacion td {
      padding: var(--conc-espacio-2);
    }
    .asiento {
      display: block;
      font-weight: var(--conc-peso-normal);
      color: var(--conc-texto-secundario);
    }
    .marca-de-diferencia {
      display: flex;
      align-items: center;
      gap: var(--conc-espacio-1);
      font: var(--conc-tipo-ayuda);
      font-weight: var(--conc-peso-semi);
      white-space: nowrap;
    }
    .no-coincide {
      font-weight: var(--conc-peso-semi);
      color: var(--conc-peligro);
    }
    ol {
      margin: 0;
      padding-left: var(--conc-espacio-5);
    }
    caption {
      caption-side: top;
      padding: var(--conc-espacio-3) 0 var(--conc-espacio-2);
      text-align: left;
      font-size: var(--conc-tamano-ayuda);
      line-height: var(--conc-interlinea-ayuda);
      font-weight: var(--conc-peso-semi);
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
      titulo: 'Cuentas por cobrar parecidas: tienen el lote y el número del vale, pero no son candidatas',
      cuentas: this.rastro().parecidas,
    },
  ]);

  /** El vale y cada cuenta por cobrar de su causa, dato a dato, para leerlos lado a lado en el panel (AP-405). */
  protected readonly filasDeLaComparacion = computed(() => {
    const comparacion = this.rastro().comparacion;
    if (comparacion === null) {
      return [];
    }
    const fila = (dato: string, campo: string, de: (registro: DatosComparados) => string) => ({
      dato,
      banco: de(comparacion.vale),
      ax: comparacion.cuentas.map((cuenta) => ({
        valor: de(cuenta),
        coincide: !cuenta.noCoinciden.includes(campo),
      })),
    });
    return [
      fila('Lote', 'lote', (registro) => registro.lote ?? '—'),
      fila('Vale', 'voucher', (registro) => registro.voucher ?? '—'),
      fila('Autorización', 'autorizacion', (registro) => registro.autorizacion ?? '—'),
      fila('Valor', 'valor', (registro) => formatearImporte(registro.valor)),
      fila('Fecha', 'fecha', (registro) => formatearFecha(registro.fecha)),
    ];
  });

  protected describirNivel(nivel: RastroDeError['busqueda']['niveles'][number]): string {
    return `${datosEnPalabras(nivel.llaves)}${nivel.conConfirmacion ? ' (lo confirma una persona)' : ' (concilia solo)'}`;
  }

  protected noCoincide(cuenta: CuentaPorCobrarDelRastro): string {
    return cuenta.noCoinciden.length === 0 ? 'Nada' : datosEnPalabras(cuenta.noCoinciden);
  }

  protected campo(campo: string | null): string {
    return campo === null ? '—' : datoEnPalabras(campo);
  }
}
