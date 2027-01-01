import { Location } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { DetalleDeVoucher as Detalle } from '../../core/api/contrato';
import { DetalleDeVoucher } from './detalle-de-voucher';

const DETALLE: Detalle = {
  vale: {
    transaccionId: 501,
    corteId: 7,
    bancoId: 3,
    liquidacion: '12387170',
    lote: '777001',
    voucher: '450021',
    autorizacion: '998811',
    marca: 'DINERS',
    fecha: '2026-11-17',
    valor: '125.40',
    estado: 'CONCILIADA',
    esRechazo: false,
  },
  origen: {
    transaccionId: 501,
    archivo: { archivoId: 3, nombre: 'LIQ-SINT-01.XLS', recibidoAt: '2026-11-25T14:00:00Z', origen: 'CARGA_MANUAL' },
    entrega: { archivoId: 2, nombre: 'entrega.zip', recibidoAt: '2026-11-25T14:00:00Z', origen: 'CARGA_MANUAL' },
    fila: 12,
    liquidacion: '12387170',
    recibido: [
      { columna: 'EUNREC', campo: 'lote', valor: '777001' },
      { columna: 'EUFEVA', campo: 'fecha_vale', valor: '20261117' },
      { columna: 'EUOTRA', campo: null, valor: 'X' },
    ],
  },
  cambios: [{ campo: 'fecha_vale', original: '20261117', transformado: '2026-11-17' }],
  cruce: {
    matchId: 41,
    tipo: 'DEBIL',
    estado: 'CONFIRMADO',
    regla: 'vale-cxc-por-fecha',
    corridaId: 20,
    cuentaPorCobrar: {
      partidaId: 901,
      lote: '00777001',
      voucher: '00450021',
      autorizacion: '9988117',
      fecha: '2026-11-17',
      valor: '125.40',
      asiento: 'AS-SINT-00003',
      perfil: 'TARJETAS DINERS SINTETICO',
    },
    diferenciaValor: '0.00',
    confirmadoPor: 'Prueba ANALISTA',
    confirmadoAt: '2026-12-06T15:00:00Z',
    llaves: ['lote', 'voucher', 'valor', 'fecha'],
    noCoinciden: ['autorizacion'],
    observacion: null,
  },
  calculos: [
    {
      concepto: 'COMISION',
      base: '125.40',
      tasa: '4.0000',
      valor: '5.02',
      regla: 'comision-diners',
      corridaId: 20,
      packVersion: '0.16.0',
    },
    { concepto: 'IVA', base: '5.02', tasa: null, valor: '0.75', regla: 'iva', corridaId: 20, packVersion: '0.16.0' },
  ],
  error: { errorId: 5, estado: 'RESUELTO_MATCH', motivo: 'SIN_REGISTRO', etiqueta: 'Sin registro contable' },
  sobrante: null,
  documentoDelErp: null,
  historia: [
    { fecha: '2026-11-25T14:00:00Z', quien: null, accion: 'Recibido', detalle: 'En el archivo LIQ-SINT-01.XLS, fila 12' },
    { fecha: '2026-12-06T15:00:00Z', quien: 'Prueba ANALISTA', accion: 'Confirmó el cruce', detalle: 'Con el asiento AS-SINT-00003' },
  ],
};

/** {@code volverA}: la lista del corte que «Ver detalle» guardó en el estado de la navegación (AP-305). */
async function abrir(transaccionId = '501', volverA?: string) {
  await TestBed.configureTestingModule({
    imports: [DetalleDeVoucher],
    providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
  }).compileComponents();
  if (volverA !== undefined) {
    TestBed.inject(Location).replaceState(`/cortes/7/vales/${transaccionId}`, '', { volverA });
  }
  const fixture = TestBed.createComponent(DetalleDeVoucher);
  fixture.componentRef.setInput('corteId', '7');
  fixture.componentRef.setInput('transaccionId', transaccionId);
  fixture.detectChanges();
  const http = TestBed.inject(HttpTestingController);
  const estable = async (): Promise<void> => {
    await fixture.whenStable();
    fixture.detectChanges();
  };
  return { http, estable, elemento: fixture.nativeElement as HTMLElement };
}

function seccion(elemento: HTMLElement, titulo: string): HTMLElement {
  return Array.from(elemento.querySelectorAll('section')).find(
    (candidata) => candidata.querySelector('h2')?.textContent?.trim() === titulo,
  ) as HTMLElement;
}

function volverAlCorte(elemento: HTMLElement): HTMLAnchorElement {
  return Array.from(elemento.querySelectorAll('a')).find((enlace) =>
    enlace.textContent?.includes('Volver a los vales'),
  ) as HTMLAnchorElement;
}

describe('DetalleDeVoucher (SCR-007)', () => {
  it('CP-051-01-9 muestra contra qué cuenta por cobrar cruzó, con qué regla y quién lo confirmó, los cálculos, lo que cambió y la historia', async () => {
    const { http, estable, elemento } = await abrir();
    http.expectOne('/api/v1/transacciones/501').flush(DETALLE);
    await estable();

    expect(elemento.querySelector('h1')?.textContent).toContain('Vale 450021');
    expect(Array.from(elemento.querySelectorAll('h2')).map((h2) => h2.textContent?.trim())).toEqual([
      'El vale frente a su cuenta por cobrar',
      'Datos',
      'Cálculos',
      'Historia',
    ]);

    const cruce = seccion(elemento, 'El vale frente a su cuenta por cobrar').textContent ?? '';
    expect(cruce).toContain('AS-SINT-00003');
    expect(cruce).toContain('vale-cxc-por-fecha');
    expect(cruce).toContain('Propuesto por el motor');
    expect(cruce).toContain('Prueba ANALISTA, el 06-dic-2026 10:00');

    const filas = seccion(elemento, 'Cálculos').querySelectorAll('.calculos li');
    expect(filas[0].textContent).toContain('Comisión');
    expect(filas[0].textContent).toContain('4,0000 %');
    expect(filas[0].textContent).toContain('USD 5,02');
    expect(filas[0].textContent).toContain('0.16.0');
    expect(filas[1].textContent).toContain('Viene en el archivo');

    const datos = seccion(elemento, 'Datos');
    const cambio = datos.querySelector('tbody tr')?.textContent ?? '';
    expect(cambio).toContain('fecha del vale');
    expect(cambio).toContain('20261117');
    expect(cambio).toContain('2026-11-17');
    expect(datos.textContent).toContain('entrega.zip');

    const historia = seccion(elemento, 'Historia');
    expect(historia.textContent).toContain('Sin registro contable');
    expect(historia.textContent).toContain('No es sobrante');
    expect(historia.textContent).toContain('Sin contabilizar');
    expect(historia.querySelectorAll('ol li').length).toBe(2);
    const irAlError = Array.from(historia.querySelectorAll('a')).find((enlace) =>
      enlace.textContent?.includes('Ir al error'),
    ) as HTMLAnchorElement;
    expect(irAlError.getAttribute('href')).toBe('/cortes/7/errores?rastro=5');
  });

  it('CP-051-01-10 sin cruce ni cálculos, cada sección lo dice', async () => {
    const { http, estable, elemento } = await abrir();
    http
      .expectOne('/api/v1/transacciones/501')
      .flush({ ...DETALLE, cruce: null, calculos: [], cambios: [], error: null });
    await estable();

    expect(seccion(elemento, 'El vale frente a su cuenta por cobrar').textContent).toContain('Sin cruce con una cuenta por cobrar.');
    expect(seccion(elemento, 'Cálculos').textContent).toContain('Sin cálculos para este vale.');
    expect(seccion(elemento, 'Datos').textContent).toContain('Ningún dato cambió al normalizarlo.');
    expect(seccion(elemento, 'Historia').textContent).toContain('Ninguno');
  });

  it('CP-051-01-11 un voucher que no existe dice que no se encontró y lleva de vuelta al corte', async () => {
    const { http, estable, elemento } = await abrir('999');
    http
      .expectOne('/api/v1/transacciones/999')
      .flush({ codigo: 'RECURSO_NO_ENCONTRADO' }, { status: 404, statusText: 'Not Found' });
    await estable();

    expect(elemento.querySelector('[role="alert"]')?.textContent).toContain('No encontramos este vale.');
    expect(elemento.querySelector('a')?.getAttribute('href')).toBe('/cortes/7/vales');
  });

  it('CP-051-01-12 «Volver a los vales» regresa a la lista del corte tal como estaba, con el foco en este voucher (AP-305)', async () => {
    const { http, estable, elemento } = await abrir('501', '/cortes/7/vales?estado=CONCILIADA,NO_CUADRADA&page=2');
    http.expectOne('/api/v1/transacciones/501').flush(DETALLE);
    await estable();

    expect(volverAlCorte(elemento).getAttribute('href')).toBe('/cortes/7/vales?estado=CONCILIADA,NO_CUADRADA&page=2');
  });

  it('CP-051-01-13 si la lista guardada no es la de este corte, «Volver a los vales» va al corte sin filtros', async () => {
    const { http, estable, elemento } = await abrir('501', '/cortes/70/vales?page=2');
    http.expectOne('/api/v1/transacciones/501').flush(DETALLE);
    await estable();

    expect(volverAlCorte(elemento).getAttribute('href')).toBe('/cortes/7/vales');
  });

  it('CP-051-01-15 pone el vale y su cuenta por cobrar lado a lado: primero lo que no coincide, después las llaves de la regla, y si cada dato coincide según el backend (AP-306; UXC-26)', async () => {
    const { http, estable, elemento } = await abrir();
    http.expectOne('/api/v1/transacciones/501').flush(DETALLE);
    await estable();

    const tabla = seccion(elemento, 'El vale frente a su cuenta por cobrar').querySelector('table') as HTMLTableElement;
    const filas = Array.from(tabla.querySelectorAll('tbody tr'));
    const titulo = (fila: Element) => fila.querySelector('th')?.textContent?.replace(/\s+/g, ' ').trim();
    expect(filas.map(titulo)).toEqual([
      'Autorización',
      'Lote llave',
      'Número de vale llave',
      'Valor llave',
      'Fecha llave',
      'Asiento',
    ]);

    const celdas = (fila: Element) => Array.from(fila.querySelectorAll('td')).map((td) => td.textContent?.trim());
    expect(celdas(filas[0])).toEqual(['998811', '9988117', 'No coincide']);
    expect(celdas(filas[1])).toEqual(['777001', '00777001', 'Coincide']);
    expect(celdas(filas[3])).toEqual(['USD 125,40', 'USD 125,40', 'Coincide']);
    expect(filas[0].classList).toContain('no-coincide');
    expect(filas[1].classList).not.toContain('no-coincide');
    expect(celdas(filas[5])).toEqual(['—', 'AS-SINT-00003', 'Solo en el ERP']);

    const texto = seccion(elemento, 'El vale frente a su cuenta por cobrar').textContent ?? '';
    expect(texto).toContain('Lo que no coincide va primero; después, los datos que exige la regla vale-cxc-por-fecha, marcados como llave.');
    expect(texto).toContain('La cuenta por cobrar se muestra como está en el ERP');
  });

  it('CP-051-01-15 un cruce manual no marca llaves y lo dice', async () => {
    const { http, estable, elemento } = await abrir();
    http.expectOne('/api/v1/transacciones/501').flush({
      ...DETALLE,
      cruce: { ...DETALLE.cruce!, tipo: 'MANUAL', regla: 'manual', llaves: [], noCoinciden: [] },
    });
    await estable();

    const seccionDelCruce = seccion(elemento, 'El vale frente a su cuenta por cobrar');
    expect(seccionDelCruce.querySelectorAll('.llave').length).toBe(0);
    expect(seccionDelCruce.textContent).toContain('Lo eligió una persona: no hay llaves de una regla.');
    expect(seccionDelCruce.querySelectorAll('tbody tr.no-coincide').length).toBe(0);
  });

  it('CP-RNF070-236 un cruce exacto que no confirmó nadie dice «Confirmado por el motor»; el que confirmó una persona, no (UXI-10)', async () => {
    const delMotor = await abrir();
    delMotor.http.expectOne('/api/v1/transacciones/501').flush({
      ...DETALLE,
      cruce: { ...DETALLE.cruce!, tipo: 'EXACTO', confirmadoPor: null, confirmadoAt: null, noCoinciden: [] },
    });
    await delMotor.estable();
    const cruce = seccion(delMotor.elemento, 'El vale frente a su cuenta por cobrar').textContent ?? '';
    expect(cruce).toContain('Confirmado por el motor');
    expect(cruce).not.toContain('Confirmado por una persona');

    TestBed.resetTestingModule();
    const deUnaPersona = await abrir();
    deUnaPersona.http.expectOne('/api/v1/transacciones/501').flush(DETALLE);
    await deUnaPersona.estable();
    expect(seccion(deUnaPersona.elemento, 'El vale frente a su cuenta por cobrar').textContent).toContain('Confirmado por una persona');
  });

  it('CP-051-01-20 lo que el motor concilió con otra autorización dice el motivo y no pide decidir (AP-542)', async () => {
    const { http, estable, elemento } = await abrir();
    const motivo = 'La autorización no coincide (998811 en el vale, 9988117 en el ERP). Lote, voucher, valor y fecha sí coinciden.';
    http.expectOne('/api/v1/transacciones/501').flush({
      ...DETALLE,
      cruce: { ...DETALLE.cruce!, tipo: 'EXACTO', estado: 'CONFIRMADO', confirmadoPor: null, confirmadoAt: null, observacion: motivo },
    });
    await estable();

    const cruce = seccion(elemento, 'El vale frente a su cuenta por cobrar');
    expect(cruce.querySelector('[role="note"]')?.textContent).toContain(motivo);
    expect(cruce.textContent).toContain('Lo cruzó el motor, con otra autorización');
    expect(cruce.textContent).toContain('Confirmado por el motor');
    expect(cruce.textContent).not.toContain('Ir a cruces por confirmar');
  });

  it('CP-051-01-16 un cruce por confirmar dice por qué y lleva a «Cruces por confirmar» del corte; uno confirmado, no', async () => {
    const propuesto = await abrir();
    propuesto.http.expectOne('/api/v1/transacciones/501').flush({
      ...DETALLE,
      vale: { ...DETALLE.vale, estado: 'PROPUESTA_DEBIL' },
      cruce: { ...DETALLE.cruce!, estado: 'PROPUESTO', confirmadoPor: null, confirmadoAt: null },
    });
    await propuesto.estable();

    const aviso = propuesto.elemento.querySelector('.por-confirmar') as HTMLElement;
    expect(aviso.textContent).toContain('Por confirmar');
    expect(aviso.textContent).toContain('una persona lo confirme o lo rechace');
    expect(aviso.querySelector('a')?.getAttribute('href')).toBe('/cortes/7/cruces');

    TestBed.resetTestingModule();
    const confirmado = await abrir();
    confirmado.http.expectOne('/api/v1/transacciones/501').flush(DETALLE);
    await confirmado.estable();
    expect(confirmado.elemento.querySelector('.por-confirmar')).toBeNull();
  });
});

describe('DetalleDeVoucher: el rediseño (UXS-10; incremento 4c)', () => {
  it('CP-RNF070-115 si falla la lectura, «Volver a intentar» vuelve a pedir el vale', async () => {
    const { http, estable, elemento } = await abrir();
    http.expectOne('/api/v1/transacciones/501').flush({ title: 'Error' }, { status: 500, statusText: 'Error' });
    await estable();

    const reintentar = Array.from(elemento.querySelectorAll('conc-diagnostico button')).find((boton) =>
      boton.textContent?.includes('Volver a intentar'),
    ) as HTMLButtonElement;
    reintentar.click();
    http.expectOne('/api/v1/transacciones/501').flush(DETALLE);
    await estable();
    expect(elemento.querySelector('h1')?.textContent).toContain('Vale 450021');
  });
});

