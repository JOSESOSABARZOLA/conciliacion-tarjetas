import { Location } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { CalculoDelVale, CruceDelVale, DetalleDeVoucher as Detalle } from '../../core/api/contrato';
import { TransaccionesApi } from '../../core/api/transacciones-api';
import { diagnosticoDe } from '../../core/http/problema';
import { Cargando } from '../../shared/cargando/cargando';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { Icono } from '../../shared/icono/icono';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';

/** Cómo se dice en pantalla cada concepto de un cálculo. */
const CONCEPTOS: Record<CalculoDelVale['concepto'], string> = {
  COMISION: 'Comisión',
  IVA: 'IVA',
  RENTA: 'Retención de la renta',
  FINANCIAMIENTO_EXCLUIDO: 'Financiamiento excluido',
  AJUSTE_CENTAVOS: 'Ajuste de centavos',
};

/** Cómo se dice en pantalla cada tipo de cruce. */
const TIPOS: Record<CruceDelVale['tipo'], string> = {
  EXACTO: 'Exacto: lo cruzó el motor',
  DEBIL: 'Propuesto por el motor',
  MANUAL: 'Elegido por una persona',
};

/** Cómo se dice en pantalla cada dato con que se cruza o que se transforma. */
const DATOS: Record<string, string> = {
  lote: 'lote',
  voucher: 'voucher',
  autorizacion: 'autorización',
  referencia: 'referencia',
  valor_total: 'valor',
  fecha_vale: 'fecha del vale',
  numero_liquidacion: 'liquidación',
  marca: 'marca',
  liquidador: 'liquidador',
};

/** Los datos que se comparan entre el vale y su cuenta por cobrar, en el orden en que los da el backend (AP-306). */
const COMPARABLES = ['lote', 'voucher', 'autorizacion', 'fecha', 'valor'] as const;
type DatoComparable = (typeof COMPARABLES)[number];

const NOMBRES_COMPARABLES: Record<DatoComparable, string> = {
  lote: 'Lote',
  voucher: 'Voucher',
  autorizacion: 'Autorización',
  fecha: 'Fecha',
  valor: 'Valor',
};

/** Una fila de la comparación: si el dato es llave de la regla y si coincide, tal como lo dice el backend. */
interface FilaDeComparacion {
  dato: DatoComparable;
  nombre: string;
  llave: boolean;
  coincide: boolean;
}

function esComparable(dato: string): dato is DatoComparable {
  return (COMPARABLES as readonly string[]).includes(dato);
}

/** La lista del corte de donde se vino, si se llegó con «Ver detalle» (AP-305). */
function listaDeOrigen(estado: unknown): string | null {
  const valor = typeof estado === 'object' && estado !== null ? (estado as Record<string, unknown>)['volverA'] : null;
  return typeof valor === 'string' ? valor : null;
}

/**
 * SCR-007: contra qué cruzó un voucher, con qué regla y qué le pasó (HU-051; OPA-086; AP-302). Solo muestra lo que da el
 * backend: no calcula nada, y los datos recibidos no se modifican (AP-262).
 */
@Component({
  selector: 'conc-detalle-de-voucher',
  imports: [
    RouterLink,
    MatButtonModule,
    Cargando,
    TarjetaDeDiagnostico,
    EtiquetaDeEstado,
    Icono,
    FechaPipe,
    FechaHoraPipe,
    ImportePipe,
  ],
  templateUrl: './detalle-de-voucher.html',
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
    dd {
      margin: 0;
    }
    .inicio-erp {
      border-inline-start: 2px solid var(--mat-sys-outline-variant);
    }
    .difiere {
      font-weight: 600;
    }
    .llave {
      font: var(--mat-sys-label-small);
      border: 1px solid var(--mat-sys-outline);
      border-radius: 4px;
      padding: 0 0.25rem;
      margin-inline-start: 0.5rem;
    }
    .por-confirmar {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0.5rem;
    }
  `,
})
export class DetalleDeVoucher implements OnInit {
  private readonly api = inject(TransaccionesApi);
  private readonly router = inject(Router);
  private readonly listaGuardada = listaDeOrigen(inject(Location).getState());

  /** El corte y el vale de la ruta {@code cortes/:corteId/vouchers/:transaccionId}. */
  readonly corteId = input.required<string>();
  readonly transaccionId = input.required<string>();

  protected readonly corte = computed(() => Number(this.corteId()));
  /**
   * «Volver al corte» regresa a la lista tal como estaba (AP-305). Solo se acepta una dirección de la lista de este
   * mismo corte; si no la hay, se va al corte sin filtros.
   */
  protected readonly volverAlCorte = computed(() => {
    const corte = `/cortes/${this.corte()}`;
    const guardada = this.listaGuardada;
    const esDeEsteCorte = guardada !== null && (guardada === corte || guardada.startsWith(`${corte}?`));
    return this.router.parseUrl(esDeEsteCorte ? guardada : corte);
  });
  /** Al volver, la lista pone el foco en este voucher. */
  protected readonly alVolver = computed(() => ({ enfocar: Number(this.transaccionId()) }));
  protected readonly detalle = signal<Detalle | null>(null);
  protected readonly noEncontrado = signal(false);
  protected readonly error = signal<Diagnostico | null>(null);

  async ngOnInit(): Promise<void> {
    try {
      this.detalle.set(await firstValueFrom(this.api.detalle(Number(this.transaccionId()))));
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 404) {
        this.noEncontrado.set(true);
      } else {
        this.error.set(diagnosticoDe(error));
      }
    }
  }

  /**
   * La comparación del vale con su cuenta por cobrar: primero las llaves de la regla, en el orden del pack, y después
   * los demás datos. Si coinciden lo dice el backend, que compara los datos normalizados: el panel no compara.
   */
  protected filas(cruce: CruceDelVale): FilaDeComparacion[] {
    const llaves = cruce.llaves.filter(esComparable);
    const resto = COMPARABLES.filter((dato) => !llaves.includes(dato));
    return [...llaves, ...resto].map((dato) => ({
      dato,
      nombre: NOMBRES_COMPARABLES[dato],
      llave: llaves.includes(dato),
      coincide: !cruce.noCoinciden.includes(dato),
    }));
  }

  protected concepto(calculo: CalculoDelVale): string {
    return CONCEPTOS[calculo.concepto] ?? calculo.concepto;
  }

  /** La tasa con la coma decimal de Ecuador (CUI-23): solo se formatea. */
  protected tasa(calculo: CalculoDelVale): string {
    return calculo.tasa === null ? 'Viene en el archivo' : `${calculo.tasa.replace('.', ',')} %`;
  }

  protected tipo(cruce: CruceDelVale): string {
    return TIPOS[cruce.tipo] ?? cruce.tipo;
  }

  protected dato(campo: string | null): string {
    return campo === null ? '—' : (DATOS[campo] ?? campo.replaceAll('_', ' '));
  }
}
