import { Location } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { CalculoDelVale, CruceDelVale, DetalleDeVoucher as Detalle } from '../../core/api/contrato';
import { TransaccionesApi } from '../../core/api/transacciones-api';
import { diagnosticoDe } from '../../core/http/problema';
import { Cargando } from '../../shared/cargando/cargando';
import { Comparador, FilaDeComparacion } from '../../shared/comparador/comparador';
import { formatearFecha, formatearImporte } from '../../shared/formato/formatos';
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
  voucher: 'Número de vale',
  autorizacion: 'Autorización',
  fecha: 'Fecha',
  valor: 'Valor',
};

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
    Comparador,
    Encabezado,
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
    @use 'puntos-de-corte' as pc;

    .franja {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(9rem, 1fr));
      gap: var(--conc-espacio-3) var(--conc-espacio-6);
      margin: 0 0 var(--conc-espacio-6);
      padding: var(--conc-espacio-4) var(--conc-espacio-5);
      align-items: end;
      background: var(--conc-superficie);
      border: 1px solid var(--conc-borde);
      border-radius: var(--conc-radio-tarjeta);
    }
    .franja div {
      display: flex;
      flex-direction: column;
      gap: var(--conc-espacio-1);
      min-width: 0;
    }
    .franja dt {
      font-size: var(--conc-tamano-leyenda);
      line-height: var(--conc-interlinea-leyenda);
      font-weight: 500;
      color: var(--conc-texto-secundario);
    }
    .franja dd {
      margin: 0;
      font-weight: 600;
      overflow-wrap: anywhere;
    }
    .franja .valor dd {
      font-family: inherit;
      font-size: var(--conc-tamano-dato);
      line-height: var(--conc-interlinea-dato);
      font-weight: 700;
    }
    .cuerpo {
      display: grid;
      grid-template-columns: minmax(0, 1fr);
      gap: 0 var(--conc-espacio-6);
      align-items: start;
    }
    @include pc.desde(pc.$amplio) {
      .cuerpo {
        grid-template-columns: minmax(0, 3fr) minmax(18rem, 2fr);
      }
    }
    .columna {
      min-width: 0;
    }
    .cuerpo > .seccion,
    .lateral p {
      margin: 0;
    }
    .cuerpo {
      margin-bottom: var(--conc-espacio-6);
    }
    .calculos,
    .linea-de-tiempo {
      margin: var(--conc-espacio-2) 0 0;
      padding: 0;
      list-style: none;
    }
    .calculos li {
      display: flex;
      justify-content: space-between;
      gap: var(--conc-espacio-3);
      padding: var(--conc-espacio-2) 0;
      border-top: 1px solid var(--conc-separador);
    }
    .calculos li:first-child {
      border-top: 0;
    }
    .concepto,
    .accion {
      font-weight: 600;
    }
    .valor-del-calculo {
      font-weight: 700;
      white-space: nowrap;
    }
    .linea-de-tiempo {
      margin-bottom: var(--conc-espacio-4);
    }
    .linea-de-tiempo li {
      position: relative;
      padding: 0 0 var(--conc-espacio-3) var(--conc-espacio-5);
    }
    .linea-de-tiempo li::before {
      content: '';
      position: absolute;
      top: 6px;
      left: 2px;
      width: 8px;
      height: 8px;
      border-radius: 50%;
      background: var(--conc-barra-neutro);
    }
    .linea-de-tiempo li:last-child::before {
      background: var(--conc-barra-informacion);
    }
    .seccion dl {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: var(--conc-espacio-1) var(--conc-espacio-4);
      // En pantalla estrecha, cada dato bajo su nombre, como las demás listas de datos (UXQ-03, AP-431; WCAG 1.4.10)
      @include pc.hasta(pc.$medio) {
        grid-template-columns: minmax(0, 1fr);
        row-gap: 0;
      }
    }
    .seccion dd + dt {
      @include pc.hasta(pc.$medio) {
        margin-top: var(--conc-espacio-2);
      }
    }
    .seccion dt {
      color: var(--conc-texto-secundario);
    }
    .seccion dd {
      margin: 0;
    }
    .por-confirmar {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--conc-espacio-2);
      margin-top: var(--conc-espacio-3);
      padding: var(--conc-espacio-2) var(--conc-espacio-3);
      border-radius: var(--conc-radio-control);
      background: var(--conc-advertencia-contenedor);
      color: var(--conc-advertencia);
    }
  `,
})
export class DetalleDeVoucher implements OnInit {
  private readonly api = inject(TransaccionesApi);
  private readonly router = inject(Router);
  private readonly listaGuardada = listaDeOrigen(inject(Location).getState());

  /** El corte y el vale de la ruta {@code cortes/:corteId/vales/:transaccionId}. */
  readonly corteId = input.required<string>();
  readonly transaccionId = input.required<string>();

  protected readonly corte = computed(() => Number(this.corteId()));
  /**
   * «Volver al corte» regresa a la lista tal como estaba (AP-305). Solo se acepta una dirección de la lista de este
   * mismo corte; si no la hay, se va al corte sin filtros.
   */
  protected readonly volverAlCorte = computed(() => {
    // La lista de vales del corte está en su pestaña (UXD-20): se vuelve a ella, con sus filtros si se guardaron
    const lista = `/cortes/${this.corte()}/vales`;
    const guardada = this.listaGuardada;
    const esDeEsteCorte = guardada !== null && (guardada === lista || guardada.startsWith(`${lista}?`));
    return this.router.parseUrl(esDeEsteCorte ? guardada : lista);
  });
  /** Al volver, la lista pone el foco en este voucher. */
  protected readonly alVolver = computed(() => ({ enfocar: Number(this.transaccionId()) }));
  protected readonly detalle = signal<Detalle | null>(null);
  protected readonly noEncontrado = signal(false);
  protected readonly error = signal<Diagnostico | null>(null);

  async ngOnInit(): Promise<void> {
    await this.cargar();
  }

  /** Lee el vale; tras un error, «Volver a intentar» lo vuelve a pedir (UXS-10). */
  protected async cargar(): Promise<void> {
    this.error.set(null);
    this.noEncontrado.set(false);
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
   * La comparación del vale con su cuenta por cobrar (UXC-26): lo que no coincide va primero (lo ordena el comparador);
   * después, las llaves de la regla en el orden del pack y los demás datos. Si coinciden lo dice el backend, que compara
   * los datos normalizados: el panel no compara. El asiento solo existe en el ERP.
   */
  protected readonly comparacion = computed<FilaDeComparacion[]>(() => {
    const detalle = this.detalle();
    const cruce = detalle?.cruce;
    if (!detalle || !cruce) {
      return [];
    }
    const { vale } = detalle;
    const cuenta = cruce.cuentaPorCobrar;
    const valores: Record<DatoComparable, [string | null, string | null]> = {
      lote: [vale.lote, cuenta.lote],
      voucher: [vale.voucher, cuenta.voucher],
      autorizacion: [vale.autorizacion, cuenta.autorizacion],
      fecha: [formatearFecha(vale.fecha), formatearFecha(cuenta.fecha)],
      valor: [formatearImporte(vale.valor), formatearImporte(cuenta.valor)],
    };
    const llaves = cruce.llaves.filter(esComparable);
    const resto = COMPARABLES.filter((dato) => !llaves.includes(dato));
    return [
      ...[...llaves, ...resto].map((dato) => ({
        dato: NOMBRES_COMPARABLES[dato],
        a: valores[dato][0],
        b: valores[dato][1],
        llave: llaves.includes(dato),
        coincide: !cruce.noCoinciden.includes(dato),
      })),
      { dato: 'Asiento', a: null, b: cuenta.asiento, coincide: null, nota: 'Solo en el ERP' },
    ];
  });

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
