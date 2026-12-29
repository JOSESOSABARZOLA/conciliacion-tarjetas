import { Provider, signal } from '@angular/core';
import { CorteActual } from '../corte/corte-actual';
import { estadoLegible } from '../../shared/estado/catalogo-de-estados';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { BreakpointObserver } from '@angular/cdk/layout';
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter, Router } from '@angular/router';
import { EstadoDeCuenta, LiquidacionContraEstadoDeCuenta } from '../../core/api/contrato';
import { Sesion } from '../../core/sesion/sesion';
import { EstadoCuenta } from './estado-cuenta';

const PROPUESTA: LiquidacionContraEstadoDeCuenta = {
  liquidacionId: 31,
  numeroLiquidacion: '12387170',
  numeroLiquidacion5d: '87170',
  fechaCorte: '2026-11-24',
  valesDesde: '2026-11-19',
  valesHasta: '2026-11-23',
  valorEsperado: '2065.12',
  acreditacion: {
    partidaId: 501,
    fecha: '2026-11-26',
    monto: '2065.12',
    concepto: '00000001-DINERS SINTETICO-N2-12387170',
    documento: 'DOC-SINT-0',
    liquidacion5d: '87170',
  },
  creditos: null,
  diferencia: '0.00',
  resultado: 'PROPUESTA',
  semaforo: 'VERDE',
  cruceBancarioId: 77,
  fechaPagoReal: null,
  fechaPago: '2026-11-26',
  origenFechaPago: 'LIQUIDADOR',
  sumas: {
    vales: 4,
    totalVale: '2150.00',
    comision: '82.50',
    valorPago: '2067.50',
    retencionIva: '1.24',
    retencionRenta: '1.14',
  },
};

/** Un crédito con un centavo más: con tolerancia cero, lo decide una persona (AP-277). */
const CON_OTRO_MONTO: LiquidacionContraEstadoDeCuenta = {
  ...PROPUESTA,
  liquidacionId: 33,
  numeroLiquidacion: '55567890',
  acreditacion: {
    partidaId: 502,
    fecha: '2026-11-26',
    monto: '2065.13',
    concepto: '00000002-DINERS SINTETICO-N2-55567890',
    documento: 'DOC-SINT-1',
    liquidacion5d: '67890',
  },
  diferencia: '0.01',
  semaforo: 'AMARILLO',
  cruceBancarioId: 78,
};

const VISTA: EstadoDeCuenta = {
  resumen: {
    propuestas: 2,
    confirmadas: 0,
    rechazadas: 0,
    porCruzar: 0,
    conDiferencia: 0,
    colisiones: 1,
    sinAcreditacion: 0,
    pendientesLegitimos: 0,
    confirmadasConDiferencia: 0,
    semaforo: { verde: 1, amarillo: 2, rojo: 0, gris: 0 },
    totales: {
      valorEsperado: '6195.36',
      acreditado: '4130.25',
      diferencia: '-2065.11',
      cuadra: false,
      sumas: {
        vales: 12,
        totalVale: '6450.00',
        comision: '247.50',
        valorPago: '6202.50',
        retencionIva: '3.72',
        retencionRenta: '3.42',
      },
    },
    creditosSinLiquidacion: { conteo: 1, monto: '150.00' },
    bancoListo: false,
    liquidacionesPorDecidir: 2,
    porConfirmarExactos: 1,
    montoPorConfirmarExactos: '2065.12',
  },
  liquidaciones: [
    PROPUESTA,
    {
      ...PROPUESTA,
      liquidacionId: 32,
      numeroLiquidacion: '55512345',
      acreditacion: null,
      diferencia: null,
      resultado: 'COLISION',
      semaforo: 'AMARILLO',
      cruceBancarioId: null,
    },
    CON_OTRO_MONTO,
  ],
  creditosSinLiquidacion: [
    {
      partidaId: 600,
      fecha: '2026-11-26',
      monto: '150.00',
      concepto: 'TRANSFERENCIA SINTETICA SIN LIQUIDACION',
      documento: 'DOC-SINT-T',
      liquidacion5d: null,
    },
  ],
};

/** Dos créditos posibles con los 5 dígitos de la liquidación: la suma y la diferencia son del backend (AP-296). */
const DOS_CREDITOS = {
  movimientos: [
    {
      partidaId: 601,
      fecha: '2026-11-26',
      monto: '1000.00',
      concepto: '00000002-DINERS SINTETICO-N2-55512345',
      documento: 'DOC-SINT-202',
      liquidacion5d: '12345',
    },
    {
      partidaId: 602,
      fecha: '2026-11-27',
      monto: '1065.12',
      concepto: '00000002-DINERS SINTETICO-N2-55512345',
      documento: 'DOC-SINT-302',
      liquidacion5d: '12345',
    },
  ],
  suma: '2065.12',
  diferencia: '0.00',
};

const CON_VARIAS: LiquidacionContraEstadoDeCuenta = {
  ...PROPUESTA,
  liquidacionId: 32,
  numeroLiquidacion: '55512345',
  acreditacion: null,
  creditos: DOS_CREDITOS,
  diferencia: null,
  resultado: 'COLISION',
  semaforo: 'AMARILLO',
  cruceBancarioId: null,
};

/** La vista con la liquidación de varias acreditaciones y sus créditos posibles (AP-296). */
const POR_REVISAR: EstadoDeCuenta = { ...VISTA, liquidaciones: [PROPUESTA, CON_VARIAS, CON_OTRO_MONTO] };

async function abrir(opera: boolean, vista: EstadoDeCuenta = VISTA, otros: Provider[] = []) {
  await TestBed.configureTestingModule({
    imports: [EstadoCuenta],
    providers: [
      ...otros,
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      { provide: Sesion, useValue: { tieneRol: () => opera } },
      // Por debajo de 1024 px: la tabla abre en la vista reducida (UXD-19)
      { provide: BreakpointObserver, useValue: { isMatched: () => true, observe: () => of({ matches: true, breakpoints: {} }) } },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(EstadoCuenta);
  fixture.componentRef.setInput('corteId', '7');
  fixture.detectChanges();
  const http = TestBed.inject(HttpTestingController);
  const estable = async (): Promise<void> => {
    await fixture.whenStable();
    fixture.detectChanges();
  };
  http.expectOne('/api/v1/cortes/7/estado-cuenta').flush(vista);
  await estable();
  return { http, estable, elemento: fixture.nativeElement as HTMLElement };
}

/** Las filas de las liquidaciones, sin las de su cálculo desplegado. */
function liquidaciones(elemento: HTMLElement): HTMLTableRowElement[] {
  return Array.from(elemento.querySelectorAll<HTMLTableRowElement>('tr[data-liquidacion]'));
}

/** El texto de una celda por el nombre de su columna, en una línea. */
function celda(fila: HTMLTableRowElement, columna: string): string | undefined {
  const encabezados = Array.from(fila.closest('table')?.querySelectorAll('thead th') ?? []);
  const indice = encabezados.findIndex((th) => th.textContent?.trim() === columna);
  return fila.children[indice]?.textContent?.replace(/\s+/g, ' ').trim();
}

/** Elige una opción de «Más acciones» de una fila. */
async function masAcciones(fila: HTMLElement, texto: string, estable: () => Promise<void>): Promise<void> {
  fila.querySelector<HTMLButtonElement>('conc-acciones-de-fila button')?.click();
  await estable();
  const opciones = document.querySelectorAll<HTMLButtonElement>('.mat-mdc-menu-item, conc-hoja-de-acciones .lista button');
  Array.from(opciones)
    .find((opcion) => opcion.textContent?.trim() === texto)
    ?.click();
  // El menú y la hoja ejecutan la acción al cerrarse
  await estable();
  await new Promise((listo) => setTimeout(listo, 0));
  await estable();
}

/**
 * La tabla abre en «Por confirmar» si hay alguna (AP-372): esto vuelve a todas. Con las tarjetas de grupo (UXC-27),
 * volver a pulsar la elegida quita el filtro.
 */
async function verTodas(elemento: HTMLElement, estable: () => Promise<void>): Promise<void> {
  elemento.querySelector<HTMLButtonElement>('conc-tarjetas-de-grupo button[aria-pressed="true"]')?.click();
  await estable();
}

function boton(raiz: ParentNode, texto: string): HTMLButtonElement {
  return Array.from(raiz.querySelectorAll('button')).find((candidato) =>
    candidato.textContent?.includes(texto),
  ) as HTMLButtonElement;
}

describe('EstadoCuenta', () => {
  it('CP-041-03-3 muestra cada liquidación con su acreditación y su resultado, y los créditos sin liquidación', async () => {
    const { elemento, estable } = await abrir(true);
    await verTodas(elemento, estable);

    const filas = elemento.querySelectorAll('table')[0].querySelectorAll('tbody tr');
    expect(filas[0].textContent).toContain('Por confirmar');
    expect(filas[0].textContent).toContain('DOC-SINT-0');
    expect(boton(filas[0], 'Confirmar')).toBeDefined();
    expect(filas[1].textContent).toContain('Varias acreditaciones posibles');
    expect(boton(filas[1], 'Confirmar')).toBeUndefined();
    expect(elemento.querySelectorAll('table')[1].textContent).toContain('TRANSFERENCIA SINTETICA SIN LIQUIDACION');
    // Sin códigos internos a la vista (iteración 2, 1.5): la regla se dice con palabras
    expect(elemento.textContent).toContain('Tolerancia cero');
    expect(elemento.textContent).not.toMatch(/\b(AP|Q)-\d+/);
  });

  it('AP-285 muestra la fecha de pago con su origen, y un guion si no hay ninguna', async () => {
    const confirmada: LiquidacionContraEstadoDeCuenta = {
      ...PROPUESTA,
      liquidacionId: 34,
      resultado: 'CONFIRMADA',
      fechaPagoReal: '2026-11-27',
      fechaPago: '2026-11-27',
      origenFechaPago: 'ESTADO_DE_CUENTA',
    };
    const sinFecha: LiquidacionContraEstadoDeCuenta = {
      ...PROPUESTA,
      liquidacionId: 35,
      fechaPago: null,
      origenFechaPago: null,
    };
    const { elemento, estable } = await abrir(false, { ...VISTA, liquidaciones: [PROPUESTA, confirmada, sinFecha] });
    await verTodas(elemento, estable);

    const celdas = liquidaciones(elemento).map((fila) => celda(fila, 'Fecha de pago'));
    expect(celdas[0]).toContain('26-nov-2026');
    expect(celdas[0]).toContain('archivo del liquidador');
    expect(celdas[1]).toContain('27-nov-2026');
    expect(celdas[1]).toContain('estado de cuenta');
    expect(celdas[1]).not.toContain('liquidador');
    expect(celdas[2]).toBe('—');
  });

  it('CP-041-02-2 confirmar un cruce lo envía y vuelve a leer el estado de cuenta', async () => {
    const { http, estable, elemento } = await abrir(true);

    boton(elemento.querySelectorAll('table')[0], 'Confirmar').click();
    await estable();
    http.expectOne('/api/v1/cruces-bancarios/77/confirmar').flush({ ...PROPUESTA, resultado: 'CONFIRMADA' });
    await estable();
    http.expectOne('/api/v1/cortes/7/estado-cuenta').flush(VISTA);
    await estable();

    expect(document.body.textContent).toContain('Liquidación 12387170 conciliada con el banco.');
  });

  it('CP-041-03-4 cruzar propone y rechazar pide el motivo', async () => {
    const { http, estable, elemento } = await abrir(true);

    // Ya cruzado, cruzar deja de ser lo principal (AP-372)
    expect(boton(elemento, 'Cruzar con el estado de cuenta')).toBeUndefined();
    boton(elemento, 'Volver a cruzar').click();
    await estable();
    http.expectOne('/api/v1/cortes/7/estado-cuenta/cruzar').flush(VISTA.resumen);
    await estable();
    http.expectOne('/api/v1/cortes/7/estado-cuenta').flush(VISTA);
    await estable();
    // CP-RNF070-258: queda un paso, así que va en una alerta con su acción y no en el aviso breve (N06)
    const aviso = elemento.querySelector('conc-alerta .alerta--informacion[role="status"]') as HTMLElement;
    expect(aviso.textContent).toContain('2 cruces por confirmar');
    expect(boton(aviso, 'Revisar')).toBeDefined();
    expect(document.querySelector('mat-snack-bar-container')).toBeNull();
    // El botón se habilita cuando termina de leer otra vez el estado de cuenta
    await estable();
    expect(boton(liquidaciones(elemento)[0], 'Confirmar').disabled).toBe(false);

    // La segunda acción de la fila va en «Más acciones» (UXI-08)
    await masAcciones(liquidaciones(elemento)[0], 'Rechazar', estable);
    const dialogo = elemento.querySelector('conc-paso-con-motivo') as HTMLElement;
    const motivo = dialogo.querySelector('textarea') as HTMLTextAreaElement;
    motivo.value = 'No es su pago';
    motivo.dispatchEvent(new Event('input'));
    boton(dialogo, 'Rechazar').click();
    await estable();

    const peticion = http.expectOne('/api/v1/cruces-bancarios/77/rechazar');
    expect(peticion.request.body).toEqual({ motivo: 'No es su pago' });
  });

  it('CP-041-01-6 muestra el semáforo de cada liquidación y filtra por color', async () => {
    const { estable, elemento } = await abrir(true);
    await verTodas(elemento, estable);

    const tabla = () => elemento.querySelectorAll('table')[0];
    expect(tabla().querySelectorAll('tbody tr')[0].textContent).toContain('Cuadra');
    expect(tabla().querySelectorAll('tbody tr')[2].textContent).toContain('Decidir');
    expect(boton(tabla().querySelectorAll('tbody tr')[2], 'Aceptar con diferencia')).toBeDefined();
    expect(boton(tabla().querySelectorAll('tbody tr')[2], 'Confirmar')).toBeUndefined();

    const decidir = boton(elemento.querySelector('conc-tarjetas-de-grupo [role="group"]') as HTMLElement, 'Decidir');
    expect(decidir.textContent).toContain('2');
    decidir.click();
    await estable();
    expect(decidir.getAttribute('aria-pressed')).toBe('true');
    const filas = tabla().querySelectorAll('tbody tr');
    expect(filas.length).toBe(2);
    expect(Array.from(filas).every((fila) => fila.textContent?.includes('Decidir'))).toBe(true);

    // Volver a pulsar la tarjeta elegida quita el filtro (UXC-27)
    decidir.click();
    await estable();
    expect(tabla().querySelectorAll('tbody tr').length).toBe(3);
  });

  it('CP-041-01-7 aceptar con diferencia pide la justificación y la envía', async () => {
    const { http, estable, elemento } = await abrir(true);

    boton(elemento, 'Aceptar con diferencia').click();
    await estable();
    const dialogo = elemento.querySelector('conc-paso-con-motivo') as HTMLElement;
    expect(dialogo.textContent).toContain('No se registra ningún asiento contable');
    boton(dialogo, 'Aceptar con diferencia').click();
    await estable();
    expect(dialogo.textContent).toContain('Escriba el motivo: es obligatorio.');
    http.expectNone('/api/v1/cruces-bancarios/78/confirmar');

    const justificacion = dialogo.querySelector('textarea') as HTMLTextAreaElement;
    justificacion.value = 'Redondeo del liquidador';
    justificacion.dispatchEvent(new Event('input'));
    boton(dialogo, 'Aceptar con diferencia').click();
    await estable();

    const peticion = http.expectOne('/api/v1/cruces-bancarios/78/confirmar');
    expect(peticion.request.body).toEqual({ justificacion: 'Redondeo del liquidador' });
    peticion.flush({ ...CON_OTRO_MONTO, resultado: 'CONFIRMADA_CON_DIFERENCIA', semaforo: 'VERDE' });
    await new Promise((listo) => setTimeout(listo, 0));
    await estable();
    http.expectOne('/api/v1/cortes/7/estado-cuenta').flush(VISTA);
    await new Promise((listo) => setTimeout(listo, 0));
    await estable();
    expect(document.body.textContent).toContain('Liquidación 55567890 conciliada con una diferencia aceptada.');
  });

  it('CP-041-01-16 muestra el control del corte con las cifras del backend: valor a pagar, acreditado, diferencia y si cuadra', async () => {
    const { elemento } = await abrir(false);

    const control = elemento.querySelector('.control') as HTMLElement;
    expect(control.textContent).toContain('No cuadra');
    expect(control.querySelector('.veredicto')?.classList).toContain('no-cuadra');
    expect(control.textContent).toContain('USD 6.195,36');
    expect(control.textContent).toContain('USD 4.130,25');
    expect(control.textContent).toContain('USD −2.065,11');
    // El conteo y el monto de los créditos sin liquidación, los del resumen, en el plegable (iteración 2, 1.12)
    expect(elemento.querySelector('details.creditos summary')?.textContent).toContain('1 crédito · USD 150,00');
    expect(control.querySelector('[role="note"]')).toBeNull();
  });

  it('CP-041-01-16 un total que cuadra con liquidaciones por decidir avisa que una diferencia puede compensar otra', async () => {
    const cuadra: EstadoDeCuenta = {
      ...VISTA,
      resumen: {
        ...VISTA.resumen,
        totales: { ...VISTA.resumen.totales, valorEsperado: '4130.25', diferencia: '0.00', cuadra: true },
        creditosSinLiquidacion: { conteo: 0, monto: '0.00' },
      },
    };
    const { elemento } = await abrir(false, cuadra);

    // Las notas van con el control, en la misma columna (UXC-25)
    const control = elemento.querySelector('.resumen') as HTMLElement;
    expect(control.querySelector('.veredicto')?.classList).toContain('cuadra');
    // Con propuestas, sin contradecir a la etapa 2 (AP-372): los montos cuadran, pero falta confirmar cada pago
    expect(control.querySelector('.veredicto')?.textContent).toContain('Los montos cuadran');
    expect(control.textContent).toContain('Falta que una persona confirme cada pago');
    expect(control.querySelector('[role="note"]')?.textContent).toContain('una diferencia puede compensar otra');
    expect(elemento.querySelector('details.creditos summary')?.textContent).toContain('Ninguno');
  });

  it('CP-041-01-16 sin liquidaciones no hay control que mostrar', async () => {
    const { elemento } = await abrir(false, { ...VISTA, liquidaciones: [] });

    expect(elemento.querySelector('.control')).toBeNull();
    expect(elemento.querySelector('.etapa-banco')).toBeNull();
  });

  it('CP-019-01-12 dice cuántas liquidaciones faltan por decidir para la etapa 2', async () => {
    const { elemento } = await abrir(false);

    const etapa = elemento.querySelector('.etapa-banco') as HTMLElement;
    expect(etapa.textContent).toContain('Etapa 2 · Decidir con el banco');
    expect(etapa.classList).toContain('pendiente');
    expect(etapa.querySelector('h2')?.textContent).toContain('2 liquidaciones esperan su confirmación');
    expect(etapa.textContent).toContain('no se concilia con las cuentas por cobrar');
    expect(etapa.querySelector('a')).toBeNull();
  });

  it('AP-411 sin ningún estado de cuenta, la etapa 2 no está lista: dice que falta cargarlo', async () => {
    const { elemento } = await abrir(false, {
      ...VISTA,
      resumen: { ...VISTA.resumen, propuestas: 0, colisiones: 0, bancoListo: false, liquidacionesPorDecidir: 0 },
    });

    const etapa = elemento.querySelector('.etapa-banco') as HTMLElement;
    expect(etapa.classList).toContain('pendiente');
    expect(etapa.querySelector('h2')?.textContent?.trim()).toBe('Falta cargar el estado de cuenta');
    expect(etapa.textContent).toContain('no se concilia con las cuentas por cobrar');
    expect(etapa.querySelector('a')).toBeNull();
  });

  it('CP-019-01-12 con la etapa 2 lista, lleva al corte para conciliar con las cuentas por cobrar', async () => {
    const lista: EstadoDeCuenta = {
      ...VISTA,
      resumen: { ...VISTA.resumen, colisiones: 0, bancoListo: true, liquidacionesPorDecidir: 0 },
    };
    const { elemento } = await abrir(false, lista);

    const etapa = elemento.querySelector('.etapa-banco') as HTMLElement;
    expect(etapa.classList).toContain('lista');
    expect(etapa.querySelector('h2')?.textContent).toContain('Etapa 2 lista');
    expect(etapa.textContent).toContain('Ninguna liquidación espera una decisión');
    const ir = etapa.querySelector('a') as HTMLAnchorElement;
    expect(ir.textContent).toContain('Ir a conciliar con las cuentas por cobrar');
    expect(ir.getAttribute('href')).toBe('/cortes/7');
    expect(etapa.querySelector('[role="note"]')).toBeNull();
  });

  it('CP-RNF070-250 con la etapa 2 lista y liquidaciones por revisar, lo dice como la franja de General y no que ninguna espera una decisión (M01)', async () => {
    for (const [colisiones, titulo, nota] of [
      [1, 'Lista para conciliar · 1 por revisar', 'No frena la etapa'],
      [2, 'Lista para conciliar · 2 por revisar', 'No frenan la etapa'],
    ] as const) {
      const { elemento } = await abrir(false, {
        ...VISTA,
        liquidaciones: Array.from({ length: colisiones }, (_, indice) => ({ ...CON_VARIAS, liquidacionId: 32 + indice })),
        resumen: { ...VISTA.resumen, colisiones, bancoListo: true, liquidacionesPorDecidir: 0 },
      });
      const etapa = elemento.querySelector('.etapa-banco') as HTMLElement;
      expect(etapa.querySelector('h2')?.textContent?.trim()).toBe(titulo);
      expect(etapa.textContent).not.toContain('Ninguna liquidación espera una decisión');
      expect(elemento.querySelector('.por-revisar')?.textContent).toContain(nota);
      // No frena la etapa: se sigue pudiendo ir a conciliar
      expect(etapa.querySelector('a')?.getAttribute('href')).toBe('/cortes/7');
      TestBed.resetTestingModule();
    }
  });

  it('CP-041-01-17 primero lo que decide; «Ver el detalle del cálculo» despliega las sumas de cada liquidación y las del corte, todas del backend', async () => {
    const { estable, elemento } = await abrir(true);
    await verTodas(elemento, estable);
    const tabla = () => elemento.querySelectorAll('table')[0];
    const encabezados = () => Array.from(tabla().querySelectorAll('thead th')).map((th) => th.textContent?.trim());
    // Las columnas que deciden van antes que el resto (DESIGN.md, Tablas financieras, regla 4; UXI-07)
    expect(encabezados()).toEqual([
      // La casilla para elegir las que cuadran (AP-372)
      '',
      'Liquidación',
      'Valor a pagar (USD)',
      'Acreditado (USD)',
      'Diferencia (USD)',
      'Resultado',
      'Semáforo',
      'Acreditación',
      'Fecha de pago',
      'Fechas de los vales',
      'Acciones',
    ]);
    const pie = () => tabla().querySelector('tfoot tr') as HTMLElement;
    const textoDelPie = () => pie().textContent?.replace(/\s+/g, ' ');
    expect(pie().textContent).toContain('Total del corte');
    expect(pie().textContent).toContain('6.195,36');
    expect(pie().textContent).toContain('4.130,25');
    expect(textoDelPie()).toContain('−2.065,11 de menos');
    expect(pie().textContent).toContain('No cuadra');
    const columnasDelPie = Array.from(pie().children).reduce((total, una) => total + Number(una.getAttribute('colspan') ?? 1), 0);
    expect(columnasDelPie).toBe(encabezados().length);
    expect(tabla().querySelectorAll('conc-calculo-de-la-liquidacion')).toHaveLength(0);

    const completa = boton(elemento, 'Ver el detalle del cálculo');
    completa.click();
    await estable();
    expect(completa.getAttribute('aria-pressed')).toBe('true');
    const calculo = (raiz: Element) =>
      Array.from(raiz.querySelectorAll('.calculo > div')).map((dato) =>
        Array.from(dato.children)
          .map((parte) => parte.textContent?.trim())
          .join(' '),
      );
    expect(tabla().querySelectorAll('tbody .fila-de-calculo')).toHaveLength(3);
    expect(calculo(tabla().querySelector('tbody .fila-de-calculo') as Element)).toEqual([
      '5 dígitos 87170',
      'Vales 4',
      'Total del vale 2.150,00',
      '− Comisión 82,50',
      '= Valor a pagar del liquidador 2.067,50',
      '− Retención de IVA 1,24',
      '− Retención de renta 1,14',
      '= Valor a pagar 2.065,12',
    ]);
    // Las sumas del corte que da el backend (AP-287)
    expect(calculo(tabla().querySelector('tfoot .fila-de-calculo') as Element)).toEqual([
      'Vales 12',
      'Total del vale 6.450,00',
      '− Comisión 247,50',
      '= Valor a pagar del liquidador 6.202,50',
      '− Retención de IVA 3,72',
      '− Retención de renta 3,42',
      '= Valor a pagar 6.195,36',
    ]);

    boton(elemento.querySelector('conc-tarjetas-de-grupo [role="group"]') as HTMLElement, 'Decidir').click();
    await estable();
    expect(pie().textContent).toContain('sin el filtro');
    expect(pie().textContent).toContain('6.195,36');
  });

  it('CP-RNF070-229 la flecha de una fila despliega solo su cálculo, lo dice al lector y no cambia con «Ver el detalle del cálculo» de las demás (UXI-07)', async () => {
    const { estable, elemento } = await abrir(true);
    await verTodas(elemento, estable);
    const flecha = (indice: number) => liquidaciones(elemento)[indice].querySelector('.flecha') as HTMLButtonElement;
    expect(flecha(0).getAttribute('aria-label')).toBe('Cálculo de la liquidación 12387170');
    expect(flecha(0).getAttribute('aria-expanded')).toBe('false');

    flecha(0).click();
    await estable();
    expect(flecha(0).getAttribute('aria-expanded')).toBe('true');
    const detalle = document.getElementById(flecha(0).getAttribute('aria-controls') ?? '') ?? elemento.querySelector('.fila-de-calculo');
    expect(detalle?.previousElementSibling).toBe(liquidaciones(elemento)[0]);
    expect(elemento.querySelectorAll('.fila-de-calculo')).toHaveLength(1);

    // Con todas desplegadas, la flecha pliega solo la suya
    boton(elemento, 'Ver el detalle del cálculo').click();
    await estable();
    flecha(1).click();
    await estable();
    expect([0, 1, 2].map((indice) => flecha(indice).getAttribute('aria-expanded'))).toEqual(['true', 'false', 'true']);
  });

  it('CP-RNF070-230 una sola acción a la vista por fila y la otra en «Más acciones», con la liquidación en su nombre (UXI-08)', async () => {
    const { estable, elemento, http } = await abrir(true, POR_REVISAR);
    await verTodas(elemento, estable);
    const visibles = liquidaciones(elemento).map((fila) =>
      Array.from(fila.querySelectorAll('td.acciones button')).map((uno) => uno.getAttribute('aria-label')),
    );
    expect(visibles).toEqual([
      ['Confirmar: liquidación 12387170', 'Más acciones de la liquidación 12387170'],
      ['Elegir el pago: liquidación 55512345', 'Más acciones de la liquidación 55512345'],
      ['Aceptar con diferencia: liquidación 55567890', 'Más acciones de la liquidación 55567890'],
    ]);
    await masAcciones(liquidaciones(elemento)[2], 'No es este pago', estable);
    expect(elemento.querySelector('conc-panel-lateral conc-paso-con-motivo')?.textContent).toContain('Rechazar el cruce');
    http.expectNone('/api/v1/cruces-bancarios/78/rechazar');
  });

  it('CP-RNF070-231 el número abre la liquidación y su movimiento en el panel lateral, con el cálculo y las mismas acciones (UXM-25)', async () => {
    const { estable, elemento } = await abrir(true, POR_REVISAR);
    await verTodas(elemento, estable);
    const abrirPanel = async (indice: number): Promise<HTMLElement> => {
      (liquidaciones(elemento)[indice].querySelector('.abre-detalle') as HTMLButtonElement).click();
      await estable();
      return elemento.querySelector('conc-panel-lateral aside') as HTMLElement;
    };
    const texto = (raiz: Element) => raiz.textContent?.replace(/\s+/g, ' ');

    const conOtroMonto = await abrirPanel(2);
    expect(conOtroMonto.querySelector('h2')?.textContent).toBe('55567890 · Por confirmar');
    expect(texto(conOtroMonto)).toContain('USD +0,01 de más');
    expect(texto(conOtroMonto)).toContain('DOC-SINT-1');
    expect(texto(conOtroMonto)).toMatch(/Total del vale ?2\.150,00/);
    expect(Array.from(conOtroMonto.querySelectorAll('footer button')).map((uno) => uno.textContent?.trim())).toEqual([
      'No es este pago',
      'Aceptar con diferencia',
    ]);
    expect(liquidaciones(elemento)[2].classList).toContain('elegida');

    const conVarias = await abrirPanel(1);
    expect(texto(conVarias)).toContain('Créditos posibles');
    expect(conVarias.querySelectorAll('table tbody tr')).toHaveLength(2);
    expect(texto(conVarias)).toContain('USD 2.065,12');

    (conVarias.querySelector('button[aria-label="Cerrar la liquidación"]') as HTMLButtonElement).click();
    await estable();
    expect(elemento.querySelector('conc-panel-lateral aside')).toBeNull();
  });

  it('CP-RNF070-232 quien solo consulta abre la liquidación, sin acciones en el panel (AP-296)', async () => {
    const { estable, elemento } = await abrir(false, POR_REVISAR);
    await verTodas(elemento, estable);
    (liquidaciones(elemento)[0].querySelector('.abre-detalle') as HTMLButtonElement).click();
    await estable();
    expect(elemento.querySelector('conc-panel-lateral aside')?.textContent).toContain('DOC-SINT-0');
    expect(elemento.querySelectorAll('conc-panel-lateral footer button')).toHaveLength(0);
  });

  it('CP-041-01-18 cualquier rol que ve el estado de cuenta descarga el libro de cuadre del corte, con su error explicado (UXA-21)', async () => {
    const { elemento, http, estable } = await abrir(false);

    boton(elemento, 'Libro de cuadre (Excel)').click();
    const peticion = http.expectOne('/api/v1/cortes/7/libro-de-cuadre.xlsx');
    expect(peticion.request.responseType).toBe('blob');
    peticion.flush(new Blob(['{}']), { status: 500, statusText: 'Error' });
    await new Promise((listo) => setTimeout(listo, 0));
    await estable();
    expect(elemento.querySelector('conc-diagnostico')).not.toBeNull();
  });

  describe('CP-041-01-36 la plantilla de apoyo (AP-403)', () => {
    const conResumen = (cambios: Partial<EstadoDeCuenta['resumen']>): EstadoDeCuenta => ({
      ...VISTA,
      resumen: { ...VISTA.resumen, ...cambios },
    });
    // La descarga, ahora un botón de la barra de descargas (UXC-31)
    const enlace = (elemento: HTMLElement) =>
      Array.from(elemento.querySelectorAll('conc-barra-de-descargas button')).find((b) => b.textContent?.includes('Plantilla (Excel)'));
    const nota = (elemento: HTMLElement) => elemento.querySelector('.falta-para-la-plantilla')?.textContent;

    it('con el banco decidido y algo pagado, quien opera la descarga', async () => {
      const { elemento } = await abrir(
        true,
        conResumen({ bancoListo: true, liquidacionesPorDecidir: 0, confirmadasConDiferencia: 1 }),
      );

      expect(enlace(elemento)).toBeDefined();
      expect(nota(elemento)).toBeUndefined();
    });

    it('con liquidaciones por decidir dice cuántas faltan en lugar del enlace', async () => {
      const { elemento } = await abrir(true);

      expect(enlace(elemento)).toBeUndefined();
      expect(nota(elemento)).toContain('cuando se decidan las 2 liquidaciones que faltan');
    });

    it('AP-411 sin estado de cuenta dice que falta cargarlo', async () => {
      const { elemento } = await abrir(true, conResumen({ bancoListo: false, liquidacionesPorDecidir: 0 }));

      expect(enlace(elemento)).toBeUndefined();
      expect(nota(elemento)).toContain('cuando se cargue y se decida el estado de cuenta');
    });

    it('sin nada pagado dice que espera al banco', async () => {
      const { elemento } = await abrir(true, conResumen({ bancoListo: true, liquidacionesPorDecidir: 0 }));

      expect(enlace(elemento)).toBeUndefined();
      expect(nota(elemento)).toContain('cuando el banco pague alguna liquidación');
    });

    it('quien solo consulta no ve ni el enlace ni la nota', async () => {
      const { elemento } = await abrir(
        false,
        conResumen({ bancoListo: true, liquidacionesPorDecidir: 0, confirmadas: 1 }),
      );

      expect(enlace(elemento)).toBeUndefined();
      expect(nota(elemento)).toBeUndefined();
    });
  });

  it('CP-041-01-29 una liquidación con varias acreditaciones posibles muestra sus créditos, su suma y su diferencia del backend, con las acciones para decidir (AP-296)', async () => {
    const { elemento, estable } = await abrir(true, POR_REVISAR);
    await verTodas(elemento, estable);

    // Una alerta corta: los créditos y la decisión están en el panel de la liquidación (M04)
    const revisar = elemento.querySelector('.por-revisar') as HTMLElement;
    expect(revisar.querySelector('h2')?.textContent).toContain('1 liquidación con varias acreditaciones por revisar');
    expect(revisar.querySelector('table')).toBeNull();
    boton(revisar, 'Revisar').click();
    await estable();
    const tabla = elemento.querySelector('conc-elegir-el-pago table') as HTMLTableElement;
    expect(tabla.querySelectorAll('tbody tr').length).toBe(2);
    expect(tabla.querySelector('tbody')?.textContent).toContain('DOC-SINT-202');
    expect(tabla.querySelector('tbody')?.textContent).toContain('DOC-SINT-302');
    // La moneda va en el encabezado de la columna (DESIGN.md, Tablas financieras, regla 1)
    expect(tabla.querySelector('thead')?.textContent).toContain('Monto (USD)');
    expect(tabla.querySelector('tfoot')?.textContent).toContain('2.065,12');
    expect(tabla.querySelector('tfoot')?.textContent).toContain('0,00');
    // Los créditos no se repiten encima del paso
    expect(elemento.querySelector('conc-detalle-de-la-liquidacion')?.textContent).not.toContain('Créditos posibles');
    boton(elemento.querySelector('conc-elegir-el-pago') as HTMLElement, 'Cancelar').click();
    await estable();
    const pie = elemento.querySelector('conc-panel-lateral footer.pie') as HTMLElement;
    expect(boton(pie, 'Elegir el pago')).toBeDefined();
    expect(boton(pie, 'Ninguno es el pago')).toBeDefined();

    const principal = elemento.querySelectorAll('table')[0];
    expect(principal.querySelectorAll('tbody tr')[1].textContent).toContain('2 créditos posibles: por revisar');
  });

  it('CP-041-01-30 elegir el pago pide al menos un crédito y envía los elegidos con la justificación', async () => {
    const { http, estable, elemento } = await abrir(true, POR_REVISAR);

    boton(elemento.querySelector('.por-revisar') as HTMLElement, 'Revisar').click();
    await estable();
    expect(document.querySelector('mat-dialog-container')).toBeNull();
    const dialogo = elemento.querySelector('conc-elegir-el-pago') as HTMLElement;
    expect(dialogo.textContent).toContain('la fecha de pago será la del último');
    boton(dialogo, 'Elegir como pago').click();
    await estable();
    expect(dialogo.textContent).toContain('Marque al menos un crédito: el que es el pago de esta liquidación.');
    // El valor a pagar, en el paso y, al enviar sin marcar, el foco en la primera casilla (F8 y F12, AP-476)
    expect(dialogo.textContent).toMatch(/Valor a pagar: USD /);
    expect(dialogo.querySelector('fieldset')?.getAttribute('aria-invalid')).toBe('true');
    expect(document.activeElement).toBe(dialogo.querySelector('fieldset input[type="checkbox"]'));
    http.expectNone('/api/v1/liquidaciones/32/decidir-acreditacion');

    dialogo.querySelectorAll<HTMLInputElement>('input[type="checkbox"]').forEach((marca) => marca.click());
    const justificacion = dialogo.querySelector('textarea') as HTMLTextAreaElement;
    justificacion.value = 'El liquidador partió el pago';
    justificacion.dispatchEvent(new Event('input'));
    boton(dialogo, 'Elegir como pago').click();
    await estable();

    const peticion = http.expectOne('/api/v1/liquidaciones/32/decidir-acreditacion');
    expect(peticion.request.body).toEqual({
      decision: 'ELEGIR',
      partidas: [601, 602],
      justificacion: 'El liquidador partió el pago',
    });
    peticion.flush({ ...CON_VARIAS, resultado: 'CONFIRMADA', semaforo: 'VERDE' });
    await estable();
    http.expectOne('/api/v1/cortes/7/estado-cuenta').flush({ ...VISTA, liquidaciones: [{ ...CON_VARIAS, resultado: 'CONFIRMADA', semaforo: 'VERDE' }] });
    await new Promise((listo) => setTimeout(listo, 0));
    await estable();
    expect(document.body.textContent).toContain('Liquidación 55512345 conciliada con el banco.');
  });

  it('CP-041-01-31 ninguno es el pago pide el motivo y lo envía', async () => {
    const { http, estable, elemento } = await abrir(true, POR_REVISAR);

    boton(elemento.querySelector('.por-revisar') as HTMLElement, 'Revisar').click();
    await estable();
    boton(elemento.querySelector('conc-elegir-el-pago') as HTMLElement, 'Cancelar').click();
    await estable();
    boton(elemento.querySelector('conc-panel-lateral footer.pie') as HTMLElement, 'Ninguno es el pago').click();
    await estable();
    const dialogo = elemento.querySelector('conc-paso-con-motivo') as HTMLElement;
    expect(dialogo.textContent).toContain('Los 2 créditos posibles quedan descartados');
    boton(dialogo, 'Ninguno es el pago').click();
    await estable();
    expect(dialogo.textContent).toContain('Escriba el motivo: es obligatorio.');
    http.expectNone('/api/v1/liquidaciones/32/decidir-acreditacion');

    const motivo = dialogo.querySelector('textarea') as HTMLTextAreaElement;
    motivo.value = 'Son de otra liquidación';
    motivo.dispatchEvent(new Event('input'));
    boton(dialogo, 'Ninguno es el pago').click();
    await estable();

    const peticion = http.expectOne('/api/v1/liquidaciones/32/decidir-acreditacion');
    expect(peticion.request.body).toEqual({ decision: 'NINGUNA', motivo: 'Son de otra liquidación' });
    peticion.flush({ ...CON_VARIAS, resultado: 'SIN_ACREDITACION', semaforo: 'ROJO' });
    await new Promise((listo) => setTimeout(listo, 0));
    await estable();
    http.expectOne('/api/v1/cortes/7/estado-cuenta').flush(VISTA);
    await new Promise((listo) => setTimeout(listo, 0));
    await estable();
    expect(document.body.textContent).toContain('Créditos descartados para la liquidación 55512345');
  });

  it('CP-041-01-32 el pago en varios créditos muestra sus créditos y la suma del backend; los descartados, sin monto (AP-296)', async () => {
    const pagada: LiquidacionContraEstadoDeCuenta = {
      ...CON_VARIAS,
      resultado: 'CONFIRMADA',
      semaforo: 'VERDE',
      diferencia: '0.00',
      cruceBancarioId: 90,
    };
    const descartada: LiquidacionContraEstadoDeCuenta = {
      ...CON_VARIAS,
      liquidacionId: 36,
      resultado: 'SIN_ACREDITACION',
      semaforo: 'ROJO',
      cruceBancarioId: 91,
    };
    const { elemento, estable } = await abrir(true, { ...VISTA, liquidaciones: [pagada, descartada] });
    await verTodas(elemento, estable);

    expect(elemento.querySelector('.por-revisar')).toBeNull();
    const filas = liquidaciones(elemento);
    expect(celda(filas[0], 'Acreditación')).toBe('Pago en 2 créditos');
    expect(celda(filas[0], 'Acreditado (USD)')).toBe('2.065,12');
    expect(celda(filas[1], 'Acreditación')).toContain('2 descartados');
    expect(celda(filas[1], 'Acreditado (USD)')).toBe('—');
    // Sus créditos, uno a uno, en el panel lateral (UXM-25): la fila va en una línea
    (filas[0].querySelector('.abre-detalle') as HTMLButtonElement).click();
    await estable();
    const panel = elemento.querySelector('conc-panel-lateral aside') as HTMLElement;
    expect(panel.textContent).toContain('Créditos del pago');
    expect(panel.textContent).toContain('DOC-SINT-202');
    expect(panel.textContent).toContain('DOC-SINT-302');
    expect(boton(filas[0], 'Elegir el pago')).toBeUndefined();
    expect(boton(filas[1], 'Elegir el pago')).toBeUndefined();
  });

  it('CP-058-01-6 un rol que solo consulta no ve cruzar ni confirmar', async () => {
    const { elemento } = await abrir(false);

    expect(boton(elemento, 'Cruzar con el estado de cuenta')).toBeUndefined();
    expect(boton(elemento, 'Confirmar')).toBeUndefined();
    expect(boton(elemento, 'Aceptar con diferencia')).toBeUndefined();
  });

  it('CP-058-01-6 un rol que solo consulta ve los créditos posibles pero no decide el pago (AP-296)', async () => {
    const { elemento, estable } = await abrir(false, POR_REVISAR);

    boton(elemento, 'Ver los créditos').click();
    await estable();
    expect(elemento.querySelector('conc-panel-lateral')?.textContent).toContain('Créditos posibles');
    expect(elemento.querySelector('conc-elegir-el-pago')).toBeNull();
    expect(boton(elemento, 'Elegir el pago')).toBeUndefined();
    expect(boton(elemento, 'Ninguno es el pago')).toBeUndefined();
  });

  it('CP-RNF070-44 la acreditación va con su documento en una línea, con el origen de la fecha para el lector', async () => {
    const { elemento } = await abrir(true);

    // Todas las filas miden lo mismo: la fecha y el documento, en una línea (F24, AP-489)
    expect(celda(liquidaciones(elemento)[0], 'Acreditación')).toBe('26-nov-2026 · DOC-SINT-0');
    expect(elemento.querySelector('table td .solo-lector')?.textContent).toMatch(/^ · del (estado de cuenta|archivo del liquidador)$/);
    expect(elemento.querySelector('.nota-de-la-tabla')?.textContent).toContain('La fecha de pago viene del estado de cuenta');
  });

  it('CP-RNF070-297 cuántas liquidaciones hay de cada resultado lo dicen solo las tarjetas, con los nombres del catálogo (M02)', async () => {
    const { elemento } = await abrir(true);

    expect(elemento.textContent).not.toContain('Liquidaciones por resultado');
    expect(elemento.querySelector('.resumen conc-control')).not.toBeNull();
    const nombres = Array.from(elemento.querySelectorAll('conc-tarjetas-de-grupo .nombre')).map((nombre) =>
      nombre.textContent?.replace('Pide acción:', '').trim(),
    );
    const delCatalogo = [
      estadoLegible('estado-cuenta', 'PROPUESTA').etiqueta,
      ...['AMARILLO', 'ROJO', 'VERDE', 'GRIS'].map((color) => estadoLegible('semaforo-estado-cuenta', color).etiqueta),
    ];
    expect([...nombres].sort()).toEqual([...delCatalogo].sort());
  });

  it('CP-RNF070-44 los créditos sin liquidación se pliegan, se buscan y se muestran de 20 en 20, sin contar lo filtrado', async () => {
    const creditos = Array.from({ length: 45 }, (_, indice) => ({
      partidaId: 700 + indice,
      fecha: '2026-11-26',
      monto: '10.00',
      concepto: indice === 44 ? 'TRANSFERENCIA SINTETICA UNICA' : `TRANSFERENCIA SINTETICA ${indice}`,
      documento: `DOC-SINT-${700 + indice}`,
      liquidacion5d: null,
    }));
    const { elemento, estable } = await abrir(false, {
      ...VISTA,
      resumen: { ...VISTA.resumen, creditosSinLiquidacion: { conteo: 45, monto: '450.00' } },
      creditosSinLiquidacion: creditos,
    });
    const plegable = elemento.querySelector('details.creditos') as HTMLDetailsElement;
    const filas = () => plegable.querySelectorAll('tbody tr');

    expect(plegable.open).toBe(true);
    expect(plegable.querySelector('summary')?.textContent).toContain('45 créditos · USD 450,00');
    expect(filas().length).toBe(20);
    boton(plegable, 'Mostrar 20 más').click();
    await estable();
    expect(filas().length).toBe(40);
    boton(plegable, 'Mostrar 20 más').click();
    await estable();
    expect(filas().length).toBe(45);
    expect(boton(plegable, 'Mostrar 20 más')).toBeUndefined();

    const buscar = plegable.querySelector('input[type="search"]') as HTMLInputElement;
    buscar.value = 'NINGUNA';
    buscar.dispatchEvent(new Event('input'));
    await estable();
    expect(filas().length).toBe(0);
    expect(plegable.querySelector('conc-estado-vacio')?.textContent).toContain('Ningún crédito coincide con la búsqueda');
    // Sin distinguir mayúsculas ni tildes
    buscar.value = ' única ';
    buscar.dispatchEvent(new Event('input'));
    await estable();
    expect(filas().length).toBe(1);
    expect(plegable.querySelector('summary')?.textContent).toContain('45 créditos');
    expect(plegable.textContent).not.toMatch(/\b1 de 45\b|\b1 crédito\b/);
  });
});

/** La vista tras confirmar: sin propuestas, la etapa 2 lista (datos sintéticos). */
const LISTA: EstadoDeCuenta = {
  ...VISTA,
  resumen: {
    ...VISTA.resumen,
    propuestas: 0,
    confirmadas: 1,
    colisiones: 0,
    bancoListo: true,
    liquidacionesPorDecidir: 0,
    porConfirmarExactos: 0,
    montoPorConfirmarExactos: '0.00',
  },
  liquidaciones: [{ ...PROPUESTA, resultado: 'CONFIRMADA' }],
};

/** Espera a que el diálogo se cierre y la pantalla siga con lo que devolvió. */
async function cerrado(estable: () => Promise<void>): Promise<void> {
  for (let vez = 0; vez < 3; vez++) {
    await estable();
  }
}

/** El diálogo abierto, con su casilla y su botón de confirmar. */
function dialogoAbierto() {
  const dialogo = document.querySelector('mat-dialog-container') as HTMLElement;
  return {
    dialogo,
    casilla: dialogo.querySelector('input[type="checkbox"]') as HTMLInputElement,
    confirmar: boton(dialogo, 'Confirmar l'),
  };
}

describe('EstadoCuenta: confirmar en bloque las que cuadran (CA-041-05)', () => {
  it('CP-041-05-7 abre en «Por confirmar», sin la columna del semáforo, de 20 en 20 con el total del backend', async () => {
    const propuestas = Array.from({ length: 25 }, (_, indice) => ({
      ...PROPUESTA,
      liquidacionId: 100 + indice,
      numeroLiquidacion: `9000${100 + indice}`,
      cruceBancarioId: 200 + indice,
    }));
    const { elemento, estable } = await abrir(true, {
      ...VISTA,
      resumen: { ...VISTA.resumen, propuestas: 25, porConfirmarExactos: 25, montoPorConfirmarExactos: '51628.00' },
      liquidaciones: [...propuestas, CON_VARIAS],
    });
    const tabla = () => elemento.querySelector('[aria-labelledby="titulo-liquidaciones"] table') as HTMLTableElement;

    expect(boton(elemento.querySelector('conc-tarjetas-de-grupo') as HTMLElement, 'Por confirmar').getAttribute('aria-pressed')).toBe(
      'true',
    );
    const encabezados = Array.from(tabla().querySelectorAll('thead th')).map((th) => th.textContent?.trim());
    expect(encabezados).not.toContain('Semáforo');
    expect(tabla().querySelectorAll('tbody tr').length).toBe(20);
    expect(elemento.querySelector('.rango')?.textContent).toBe('1–20 de 25 liquidaciones por confirmar');
    boton(elemento.querySelector('conc-paginacion') as HTMLElement, 'Siguiente').click();
    await estable();
    expect(tabla().querySelectorAll('tbody tr').length).toBe(5);
    expect(elemento.querySelector('.rango')?.textContent).toBe('21–25 de 25 liquidaciones por confirmar');
    expect(elemento.querySelector('.etapa-banco h2')?.textContent).toContain('25 liquidaciones esperan su confirmación');
    expect(boton(elemento, 'Confirmar las 25 que cuadran')).toBeDefined();
  });

  it('CP-041-05-8 «Confirmar las que cuadran» solo aparece si alguna cuadra y para quien opera, con el conteo y el monto del backend', async () => {
    const opera = await abrir(true);
    const etapa = opera.elemento.querySelector('.etapa-banco') as HTMLElement;
    expect(etapa.textContent).toContain('1 cuadra al centavo · USD 2.065,12');
    expect(etapa.textContent).toContain('Hay propuestas con otro monto');
    expect(etapa.textContent).toContain('1 con varias acreditaciones');
    expect(boton(etapa, 'Confirmar la que cuadra')).toBeDefined();
    expect(boton(etapa, 'Revisar una por una')).toBeDefined();
    TestBed.resetTestingModule();

    const consulta = await abrir(false);
    expect(boton(consulta.elemento, 'que cuadra')).toBeUndefined();
    expect(consulta.elemento.querySelectorAll('mat-checkbox').length).toBe(0);
    TestBed.resetTestingModule();

    const ninguna = await abrir(true, {
      ...VISTA,
      resumen: { ...VISTA.resumen, porConfirmarExactos: 0, montoPorConfirmarExactos: '0.00' },
    });
    expect(boton(ninguna.elemento, 'que cuadra')).toBeUndefined();
  });

  it('CP-041-05-9 el diálogo exige la declaración; al confirmar envía todas, no se cierra mientras confirma y, con la etapa lista, lleva a conciliar', async () => {
    const { http, estable, elemento } = await abrir(true);

    boton(elemento, 'Confirmar la que cuadra').click();
    await estable();
    const { dialogo, casilla, confirmar } = dialogoAbierto();
    expect(dialogo.textContent).toContain('¿Confirmar la liquidación?');
    expect(dialogo.textContent).toContain('registrada a su nombre en la auditoría');
    expect(dialogo.textContent).toContain('USD 2.065,12');
    expect(dialogo.textContent).toContain('USD 0,00');
    confirmar.click();
    await estable();
    expect(dialogo.textContent).toContain('Marque que revisó el estado de cuenta');
    http.expectNone('/api/v1/cortes/7/estado-cuenta/confirmar-exactos');

    casilla.click();
    await estable();
    confirmar.click();
    await estable();
    const peticion = http.expectOne('/api/v1/cortes/7/estado-cuenta/confirmar-exactos');
    expect(peticion.request.body).toEqual({ revisado: true });
    expect(confirmar.textContent).toContain('Confirmando…');
    expect(confirmar.getAttribute('aria-disabled')).toBe('true');
    expect(boton(dialogo, 'Cancelar').disabled).toBe(true);
    peticion.flush({ confirmados: 1, omitidos: [], resumen: LISTA.resumen });
    await cerrado(estable);
    http.expectOne('/api/v1/cortes/7/estado-cuenta').flush(LISTA);
    await estable();

    expect(document.body.textContent).toContain('1 liquidación confirmada y conciliada con el banco.');
    const etapa = elemento.querySelector('.etapa-banco') as HTMLElement;
    expect(etapa.classList).toContain('lista');
    expect(etapa.querySelector('a')?.textContent).toContain('Ir a conciliar con las cuentas por cobrar');
  });

  it('CP-041-05-10 solo se eligen las que cuadran; se confirman las elegidas y las que no entraron se muestran con su motivo', async () => {
    const { http, estable, elemento } = await abrir(true);
    const filas = () => elemento.querySelectorAll('table')[0].querySelectorAll('tbody tr');

    // La que cuadra lleva su casilla, con el número para el lector; la de otro monto, no
    const casilla = filas()[0].querySelector('mat-checkbox input') as HTMLInputElement;
    expect(filas()[0].querySelector('mat-checkbox')?.getAttribute('aria-label') ?? casilla.getAttribute('aria-label')).toBe(
      'Elegir la liquidación 12387170',
    );
    expect(filas()[1].querySelector('mat-checkbox')).toBeNull();
    const barra = elemento.querySelector('.barra-de-seleccion') as HTMLElement;
    expect(barra.getAttribute('aria-live')).toBe('polite');
    expect(barra.textContent?.trim()).toBe('');

    casilla.click();
    await estable();
    expect(barra.textContent).toContain('1 elegida');
    boton(barra, 'Quitar la selección').click();
    await estable();
    expect(barra.textContent?.trim()).toBe('');

    (elemento.querySelector('thead mat-checkbox input') as HTMLInputElement).click();
    await estable();
    expect(barra.textContent).toContain('1 elegida');
    boton(barra, 'Confirmar la elegida').click();
    await estable();
    const { dialogo, casilla: declaracion, confirmar } = dialogoAbierto();
    expect(dialogo.querySelector('.elegidas')?.textContent).toContain('Liquidación 12387170');
    declaracion.click();
    await estable();
    confirmar.click();
    await estable();
    const peticion = http.expectOne('/api/v1/cortes/7/estado-cuenta/confirmar-exactos');
    expect(peticion.request.body).toEqual({ revisado: true, cruceIds: [77] });
    peticion.flush({
      confirmados: 0,
      omitidos: [{ cruceId: 77, motivo: 'La liquidación 12387170 está CONFIRMADA: ya no está por confirmar' }],
      resumen: VISTA.resumen,
    });
    await cerrado(estable);
    http.expectOne('/api/v1/cortes/7/estado-cuenta').flush(VISTA);
    await estable();

    const omitidos = elemento.querySelector('.etapa-banco .omitidos') as HTMLElement;
    expect(omitidos.getAttribute('role')).toBe('status');
    expect(omitidos.textContent).toContain('La liquidación 12387170 está CONFIRMADA');
    expect(barra.textContent?.trim()).toBe('');
  });

  it('CP-041-05-11 si otra persona trató un cruce mientras tanto (409), no se confirma nada: el motivo sale en la ventana y, al cerrarla, la tabla se vuelve a leer', async () => {
    const { http, estable, elemento } = await abrir(true);

    boton(elemento, 'Confirmar la que cuadra').click();
    await estable();
    const { dialogo, casilla, confirmar } = dialogoAbierto();
    casilla.click();
    await estable();
    confirmar.click();
    await estable();
    http.expectOne('/api/v1/cortes/7/estado-cuenta/confirmar-exactos').flush(
      {
        status: 409,
        codigo: 'TRANSICION_INVALIDA',
        quePaso: 'El cruce 77 dejó de estar propuesto mientras se confirmaba el bloque: no se confirmó ninguna.',
      },
      { status: 409, statusText: 'Conflict' },
    );
    await cerrado(estable);

    expect(dialogo.querySelector('conc-diagnostico')?.textContent).toContain('El cruce 77 dejó de estar propuesto');
    expect(casilla.checked).toBe(true);
    boton(dialogo, 'Cancelar').click();
    await cerrado(estable);
    http.expectOne('/api/v1/cortes/7/estado-cuenta').flush(VISTA);
    await estable();
    expect(elemento.querySelector('conc-diagnostico')).toBeNull();
  });
});

describe('EstadoCuenta: el rediseño (UXS-07; incremento 4b)', () => {
  it('CP-RNF070-109 la diferencia lleva signo, icono y palabra, y se destaca solo si el servidor dice que hay una que decidir', async () => {
    const { elemento, estable } = await abrir(true);
    await verTodas(elemento, estable);
    const [queCuadra, , conOtroMonto] = liquidaciones(elemento);

    const destacada = conOtroMonto.querySelector('td.con-diferencia');
    expect(destacada?.querySelector('conc-icono')).not.toBeNull();
    expect(celda(conOtroMonto, 'Diferencia (USD)')).toBe('+0,01 de más');
    expect(queCuadra.querySelector('td.con-diferencia')).toBeNull();
    expect(celda(queCuadra, 'Diferencia (USD)')).toBe('0,00');
    // Y en el control del corte, dentro de su sección y sin otro marco (F24, AP-489)
    const control = elemento.querySelector('conc-control') as HTMLElement;
    expect(control.classList).toContain('incrustado');
    expect(control.querySelector('.destacada .valor')?.textContent?.replace(/\s+/g, ' ').trim()).toBe('USD −2.065,11 de menos');
  });

  it('CP-RNF070-258 una sola acción rellena en la pantalla: la que hace avanzar (N03)', async () => {
    const rellenas = (raiz: HTMLElement) =>
      Array.from(raiz.querySelectorAll('.mat-mdc-unelevated-button')).map((uno) => uno.textContent?.replace(/\s+/g, ' ').trim());
    const conDosPorRevisar: EstadoDeCuenta = {
      ...POR_REVISAR,
      resumen: { ...VISTA.resumen, bancoListo: true },
      liquidaciones: [CON_VARIAS, { ...CON_VARIAS, liquidacionId: 999 }],
    };
    // Con la etapa lista y créditos por elegir, solo «Ir a conciliar»
    const lista = await abrir(true, conDosPorRevisar);
    expect(rellenas(lista.elemento)).toEqual(['Ir a conciliar con las cuentas por cobrar']);
  });

  it('CP-RNF070-310 con el corte ya conciliado y una por revisar, la principal es «Revisar» y no se manda a conciliar otra vez (F1)', async () => {
    const corte = signal({ etapas: { conciliada: true } });
    const { elemento } = await abrir(true, {
      ...POR_REVISAR,
      resumen: { ...VISTA.resumen, bancoListo: true, colisiones: 1 },
      liquidaciones: [CON_VARIAS],
    }, [{ provide: CorteActual, useValue: { corte, recargar: () => Promise.resolve(null) } }]);
    const rellenas = Array.from(elemento.querySelectorAll('.mat-mdc-unelevated-button')).map((uno) => uno.textContent?.trim());
    expect(rellenas).toEqual(['Revisar']);
    const etapa = elemento.querySelector('conc-etapa-banco') as HTMLElement;
    expect(etapa.textContent).toContain('El corte ya se concilió con las cuentas por cobrar');
    expect(etapa.querySelector('h2')?.textContent).toContain('Conciliado · 1 por revisar');
    expect(etapa.querySelector('a')).toBeNull();
  });

  it('CP-RNF070-258 al elegir liquidaciones, la rellena es la de la selección (N03)', async () => {
    const { elemento, estable } = await abrir(true);
    (elemento.querySelector('tbody .eleccion input') as HTMLInputElement).click();
    await estable();
    const rellenas = Array.from(elemento.querySelectorAll('.mat-mdc-unelevated-button')).map((uno) => uno.textContent?.trim());
    expect(rellenas).toEqual(['Confirmar la elegida']);
  });

  it('CP-RNF070-110 si una acción falla, el error se explica junto a su fila y no arriba de la pantalla', async () => {
    const { elemento, estable, http } = await abrir(true);
    boton(elemento.querySelector('tbody') as HTMLElement, 'Confirmar').click();
    http.expectOne('/api/v1/cruces-bancarios/77/confirmar').flush(
      { title: 'Conflicto', quePaso: 'Otra persona ya trató este cruce.' },
      { status: 409, statusText: 'Conflicto' },
    );
    await new Promise((listo) => setTimeout(listo, 0));
    await estable();

    const error = elemento.querySelector('tbody tr.error-de-fila') as HTMLElement;
    expect(error.textContent).toContain('Otra persona ya trató este cruce.');
    expect(error.previousElementSibling?.getAttribute('data-liquidacion')).toBe(String(PROPUESTA.liquidacionId));
  });

  it('CP-RNF070-111 el filtro por resultado va a la dirección (UXD-24)', async () => {
    const { elemento, estable } = await abrir(true);
    boton(elemento.querySelector('conc-tarjetas-de-grupo') as HTMLElement, 'Decidir').click();
    await estable();
    expect(TestBed.inject(Router).url).toContain('resultado=AMARILLO');
  });
});

describe('EstadoCuenta: decidir una liquidación dentro de su panel (N12)', () => {
  it('CP-RNF070-277 aceptar, rechazar y «Ninguno es el pago» van en el panel; si fallan, el error sale en el paso con el motivo escrito', async () => {
    const { http, estable, elemento } = await abrir(true, POR_REVISAR);
    await verTodas(elemento, estable);
    await masAcciones(liquidaciones(elemento)[2], 'No es este pago', estable);
    expect(document.querySelector('mat-dialog-container')).toBeNull();
    const paso = elemento.querySelector('conc-panel-lateral conc-paso-con-motivo') as HTMLElement;
    const motivo = paso.querySelector('textarea') as HTMLTextAreaElement;
    motivo.value = 'Es de otra semana';
    motivo.dispatchEvent(new Event('input'));
    boton(paso, 'Rechazar').click();
    boton(paso, 'Rechazar').click();
    await estable();
    // Una sola petición, aunque se pulse dos veces
    http.expectOne('/api/v1/cruces-bancarios/78/rechazar').flush(
      { status: 409, quePaso: 'El cruce ya no está propuesto.' },
      { status: 409, statusText: 'Conflict' },
    );
    await new Promise((listo) => setTimeout(listo, 0));
    await estable();
    expect(paso.querySelector('conc-diagnostico')?.textContent).toContain('El cruce ya no está propuesto.');
    expect(motivo.value).toBe('Es de otra semana');
  });

  it('CP-RNF070-278 «Confirmar» desde el pie del panel no lo cierra: dice en él lo hecho o el error, y ofrece la siguiente', async () => {
    const { http, estable, elemento } = await abrir(true, POR_REVISAR);
    await verTodas(elemento, estable);
    (liquidaciones(elemento)[0].querySelector('.abre-detalle') as HTMLButtonElement).click();
    await estable();
    const panel = elemento.querySelector('conc-panel-lateral aside') as HTMLElement;
    boton(panel, 'Confirmar').click();
    http.expectOne('/api/v1/cruces-bancarios/77/confirmar').flush(
      { status: 409, quePaso: 'El cruce ya no está propuesto.' },
      { status: 409, statusText: 'Conflict' },
    );
    await new Promise((listo) => setTimeout(listo, 0));
    await estable();
    expect(panel.querySelector('conc-diagnostico')?.textContent).toContain('El cruce ya no está propuesto.');

    boton(panel, 'Confirmar').click();
    http.expectOne('/api/v1/cruces-bancarios/77/confirmar').flush({ ...PROPUESTA, resultado: 'CONFIRMADA' });
    await new Promise((listo) => setTimeout(listo, 0));
    http.expectOne('/api/v1/cortes/7/estado-cuenta').flush(POR_REVISAR);
    await new Promise((listo) => setTimeout(listo, 0));
    await estable();
    expect(panel.querySelector('conc-diagnostico')).toBeNull();
    expect(panel.textContent).toContain('Liquidación 12387170 conciliada con el banco.');
    expect(panel.querySelector('[data-siguiente]')?.textContent).toContain('Siguiente por decidir: 55567890');
  });
});

describe('EstadoCuenta: el pago que falta y el corte cerrado', () => {
  const SIN_PAGO: LiquidacionContraEstadoDeCuenta = {
    ...PROPUESTA,
    acreditacion: null,
    diferencia: null,
    cruceBancarioId: null,
    resultado: 'SIN_ACREDITACION',
    semaforo: 'ROJO',
  };

  it('CP-RNF070-326 «Falta el pago» dice qué hacer y lleva a Carga de archivos; quien solo consulta no ve la acción (F6)', async () => {
    const { elemento, estable } = await abrir(true, { ...VISTA, liquidaciones: [SIN_PAGO] });
    await verTodas(elemento, estable);
    const accion = liquidaciones(elemento)[0].querySelector('.acciones button') as HTMLButtonElement;
    expect(accion.textContent?.trim()).toBe('Ver qué hacer');
    accion.click();
    await estable();
    const aviso = document.querySelector('.falta-el-pago') as HTMLElement;
    expect(aviso.textContent).toContain('sus vales siguen esperando al banco');
    expect(aviso.textContent).toContain('Volver a cruzar');
    expect(aviso.querySelector('a')?.getAttribute('href')).toBe('/carga');
    TestBed.resetTestingModule();

    const consulta = await abrir(false, { ...VISTA, liquidaciones: [SIN_PAGO] });
    await verTodas(consulta.elemento, consulta.estable);
    expect(liquidaciones(consulta.elemento)).toHaveLength(1);
    expect(consulta.elemento.textContent).not.toContain('Ver qué hacer');
  });

  it('CP-RNF070-327 con el corte cerrado solo se consulta y se descarga: sin cruzar, decidir ni confirmar (F46)', async () => {
    const { elemento } = await abrir(true, POR_REVISAR, [{ provide: CorteActual, useValue: { corte: signal({ estado: 'CERRADO', etapas: { conciliada: true } }) } }]);
    expect(elemento.textContent).toContain('Corte cerrado: solo consulta.');
    expect(elemento.querySelector('conc-etapa-banco')).toBeNull();
    expect(elemento.textContent).not.toMatch(/Volver a cruzar|Cruzar con el estado de cuenta/);
    expect(elemento.querySelector('tbody input, tbody .acciones')).toBeNull();
    expect(elemento.querySelector('conc-barra-de-descargas')?.textContent).toContain('Libro de cuadre');
  });
});
