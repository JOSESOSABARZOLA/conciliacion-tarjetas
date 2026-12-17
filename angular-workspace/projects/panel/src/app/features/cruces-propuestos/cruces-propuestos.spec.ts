import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter } from '@angular/router';
import { CandidataDeCruce, CrucePropuesto, Pagina } from '../../core/api/contrato';
import { Sesion } from '../../core/sesion/sesion';
import { CrucesPropuestos } from './cruces-propuestos';

const LISTA = '/api/v1/cortes/7/matches-debiles?estado=PROPUESTO&page=0&size=50';

const SIN_OTRA: CrucePropuesto = {
  matchId: 41,
  estado: 'PROPUESTO',
  regla: 'vale-cxc-por-fecha',
  vale: {
    transaccionId: 501,
    liquidacion: '12387170',
    lote: '777001',
    voucher: '450021',
    autorizacion: '998811',
    fecha: '2026-11-17',
    valor: '125.40',
  },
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
  noCoinciden: ['autorizacion'],
  candidatasAlternas: 0,
  porImporte: false,
  otrasDelLoteYVoucher: [],
};

const CON_OTRA: CrucePropuesto = {
  ...SIN_OTRA,
  matchId: 42,
  vale: { ...SIN_OTRA.vale, transaccionId: 502, voucher: '450022' },
  cuentaPorCobrar: { ...SIN_OTRA.cuentaPorCobrar, partidaId: 902, asiento: 'AS-SINT-00004' },
  candidatasAlternas: 1,
};

const PAGINA: Pagina<CrucePropuesto> = {
  content: [SIN_OTRA, CON_OTRA],
  page: 0,
  size: 50,
  totalElements: 2,
  totalPages: 1,
};

const CANDIDATAS: CandidataDeCruce[] = [
  { cuentaPorCobrar: CON_OTRA.cuentaPorCobrar, propuesta: true, noCoinciden: ['autorizacion'] },
  {
    cuentaPorCobrar: { ...CON_OTRA.cuentaPorCobrar, partidaId: 950, asiento: 'AS-SINT-00021', fecha: '2026-11-16' },
    propuesta: false,
    noCoinciden: ['autorizacion', 'fecha'],
  },
];

async function abrir(opera: boolean, primera: Pagina<CrucePropuesto> = PAGINA) {
  await TestBed.configureTestingModule({
    imports: [CrucesPropuestos],
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      { provide: Sesion, useValue: { tieneRol: () => opera } },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(CrucesPropuestos);
  fixture.componentRef.setInput('corteId', '7');
  fixture.detectChanges();
  const http = TestBed.inject(HttpTestingController);
  const estable = async (): Promise<void> => {
    await fixture.whenStable();
    fixture.detectChanges();
  };
  http.expectOne(LISTA).flush(primera);
  await estable();
  return { http, estable, elemento: fixture.nativeElement as HTMLElement };
}

function casilla(raiz: ParentNode): HTMLInputElement {
  return raiz.querySelector('input[type="checkbox"]') as HTMLInputElement;
}

function boton(raiz: ParentNode, texto: string): HTMLButtonElement {
  return Array.from(raiz.querySelectorAll('button')).find((candidato) =>
    candidato.textContent?.includes(texto),
  ) as HTMLButtonElement;
}

describe('CrucesPropuestos', () => {
  it('CP-020-02-6 muestra cada cruce propuesto en su tarjeta, con las dos autorizaciones, lo que no coincide y sus acciones', async () => {
    const { elemento } = await abrir(true);

    const filas = elemento.querySelectorAll('.cruce');
    expect(filas.length).toBe(2);
    expect(filas[0].textContent).toContain('998811');
    expect(filas[0].textContent).toContain('9988117');
    expect(filas[0].textContent).toContain('En el ERP tiene otra autorización');
    expect(filas[0].textContent).toContain('Por confirmar');
    const celdas = Array.from(filas[0].querySelectorAll('td')).map((td) => td.textContent?.trim() ?? '');
    expect(celdas).toContain('AS-SINT-00003');
    expect(filas[0].textContent).toContain('vale-cxc-por-fecha');
    expect(celdas.filter((celda) => celda === '17-nov-2026').length).toBe(2);
    expect(celdas.filter((celda) => celda.includes('125,40')).length).toBe(2);
    const autorizacion = Array.from(filas[0].querySelectorAll('.comparacion tbody tr')).find(
      (fila) => fila.querySelector('th')?.textContent?.trim() === 'Autorización',
    ) as HTMLElement;
    expect(autorizacion.querySelector('.difiere')?.textContent?.trim()).toBe('9988117');
    expect(autorizacion.querySelector('.resultado')?.textContent?.trim()).toBe('No coincide');
    expect(filas[0].querySelectorAll('.comparacion .resultado:not(.no-coincide)').length).toBe(4);
    expect(elemento.querySelector('[role="status"]')?.textContent?.trim()).toBe('2 por revisar');
    expect(boton(filas[0], 'Confirmar')).toBeDefined();
    expect(boton(filas[0], 'Elegir otra')).toBeUndefined();
    expect(boton(filas[1], 'Elegir otra')).toBeDefined();
    expect(elemento.textContent).toContain('no se modifican');
  });

  it('CP-020-02-7 confirmar un cruce lo envía sin cambiar nada más y vuelve a leer la lista', async () => {
    const { http, estable, elemento } = await abrir(true);

    boton(elemento.querySelectorAll('.cruce')[0], 'Confirmar').click();
    await estable();
    const peticion = http.expectOne('/api/v1/matches/41/confirmar');
    expect(peticion.request.body).toEqual({});
    peticion.flush({ estado: 'CONFIRMADO', confirmadoPor: 'Prueba ANALISTA', confirmadoAt: '2026-12-06T15:00:00Z' });
    await estable();
    http.expectOne(LISTA).flush({ ...PAGINA, content: [CON_OTRA], totalElements: 1 });
    await estable();

    expect(document.body.textContent).toContain(
      'Cruce del vale 450021 confirmado por Prueba ANALISTA el 06-dic-2026 10:00.',
    );
    expect(elemento.querySelectorAll('.cruce').length).toBe(1);
  });

  it('CP-020-03-2 con otra candidata, se elige en el diálogo y se envía la elegida', async () => {
    const { http, estable, elemento } = await abrir(true);

    boton(elemento, 'Elegir otra').click();
    await estable();
    http.expectOne('/api/v1/matches/42/candidatas').flush({ candidatas: CANDIDATAS });
    await estable();
    const dialogo = document.querySelector('mat-dialog-container') as HTMLElement;
    expect(dialogo.textContent).toContain('(la propuesta)');
    const opciones = dialogo.querySelectorAll<HTMLInputElement>('input[type="radio"]');
    expect(opciones[0].checked).toBe(true);
    opciones[1].click();
    await estable();
    boton(dialogo, 'Cruzar con la elegida').click();
    await estable();

    const peticion = http.expectOne('/api/v1/matches/42/confirmar');
    expect(peticion.request.body).toEqual({ partidaElegidaId: 950 });
  });

  it('CP-020-02-8 rechazar pide el motivo y lo envía', async () => {
    const { http, estable, elemento } = await abrir(true);

    boton(elemento.querySelectorAll('.cruce')[0], 'Rechazar').click();
    await estable();
    const dialogo = document.querySelector('mat-dialog-container') as HTMLElement;
    boton(dialogo, 'Rechazar').click();
    await estable();
    http.expectNone('/api/v1/matches/41/rechazar');
    const motivo = dialogo.querySelector('textarea') as HTMLTextAreaElement;
    motivo.value = 'No es la venta de este vale';
    motivo.dispatchEvent(new Event('input'));
    boton(dialogo, 'Rechazar').click();
    await estable();

    const peticion = http.expectOne('/api/v1/matches/41/rechazar');
    expect(peticion.request.body).toEqual({ motivo: 'No es la venta de este vale' });
  });

  it('CP-020-02-9 en bloque se envían solo los que no tienen otra candidata, y se muestra el que no se confirmó', async () => {
    const { http, estable, elemento } = await abrir(true);

    expect(boton(elemento, 'Confirmar 1 elegido')).toBeUndefined();
    casilla(elemento.querySelector('.elegir-todos') as HTMLElement).click();
    await estable();
    expect(elemento.querySelector('conc-encabezado')?.textContent).toContain('Confirmar 1 elegido');
    boton(elemento, 'Confirmar 1 elegido').click();
    await estable();
    boton(document.querySelector('mat-dialog-container') as HTMLElement, 'Confirmar').click();
    await estable();
    const peticion = http.expectOne('/api/v1/matches/confirmar-lote');
    expect(peticion.request.body).toEqual({ matchIds: [41] });
    peticion.flush({
      confirmados: [],
      rechazados: [{ matchId: 41, quePaso: 'No se confirmó', porQue: 'El cruce 41 ya no está propuesto' }],
    });
    await estable();
    http.expectOne(LISTA).flush(PAGINA);
    await estable();

    expect(elemento.querySelector('[role="alert"]')?.textContent).toContain('El cruce 41 ya no está propuesto');
    expect(document.body.textContent).toContain('0 cruces confirmados.');
  });

  it('CP-021-01-12 la propuesta por el importe dice por qué espera, no entra en el bloque y se confirma sola', async () => {
    const porImporte: CrucePropuesto = {
      ...SIN_OTRA,
      matchId: 43,
      regla: 'vale-cxc',
      vale: { ...SIN_OTRA.vale, transaccionId: 503, voucher: '450023' },
      cuentaPorCobrar: { ...SIN_OTRA.cuentaPorCobrar, partidaId: 903, autorizacion: '998811' },
      noCoinciden: [],
      porImporte: true,
    };
    const { http, estable, elemento } = await abrir(true, { ...PAGINA, content: [SIN_OTRA, porImporte], totalElements: 2 });

    const fila = elemento.querySelectorAll('.cruce')[1];
    expect(fila.textContent).toContain('En el ERP hay otra cuenta por cobrar con el mismo lote, número de vale y autorización, pero con otro importe; se propone la única con el importe del vale');
    expect(boton(fila, 'Elegir otra')).toBeUndefined();
    expect(casilla(fila).disabled).toBe(true);
    expect(casilla(elemento.querySelectorAll('.cruce')[0]).disabled).toBe(false);

    boton(fila, 'Confirmar').click();
    await estable();
    expect(http.expectOne('/api/v1/matches/43/confirmar').request.body).toEqual({});
  });

  it('CP-020-02-14 la propuesta por la fecha dice cuántos días se separa la del ERP y si es posterior o anterior (AP-402)', async () => {
    const conFecha = (matchId: number, fecha: string | null): CrucePropuesto => ({
      ...SIN_OTRA,
      matchId,
      regla: 'vale-cxc',
      cuentaPorCobrar: { ...SIN_OTRA.cuentaPorCobrar, autorizacion: '998811', fecha },
      noCoinciden: ['fecha'],
    });
    const content = [conFecha(44, '2026-11-24'), conFecha(45, '2026-11-16'), conFecha(46, null)];
    const { elemento } = await abrir(true, { ...PAGINA, content, totalElements: 3 });

    const porQue = [...elemento.querySelectorAll('.por-que')].map((parrafo) => parrafo.textContent);
    expect(porQue[0]).toContain('Coinciden el lote, el número de vale, la autorización y el valor, pero la fecha en el ERP es 7 días posterior a la del vale');
    expect(porQue[1]).toContain('la fecha en el ERP es 1 día anterior a la del vale');
    expect(porQue[2]).toContain('en el ERP no tiene fecha');
  });

  it('CP-021-01-16 la propuesta por el importe muestra las otras cuentas por cobrar de su lote y su voucher, con lo que no coincide', async () => {
    const porImporte: CrucePropuesto = {
      ...SIN_OTRA,
      matchId: 44,
      regla: 'vale-cxc',
      cuentaPorCobrar: { ...SIN_OTRA.cuentaPorCobrar, partidaId: 904, autorizacion: '998811' },
      noCoinciden: ['fecha'],
      porImporte: true,
      otrasDelLoteYVoucher: [
        {
          partidaId: 905,
          asiento: 'AS-SINT-00009',
          lote: '00777001',
          voucher: '00450021',
          autorizacion: '998811',
          fecha: '2026-11-17',
          valor: '62.70',
          perfil: 'TARJETAS DINERS SINTETICO',
          noCoinciden: ['valor'],
          cruzadaConOtroVale: false,
        },
        {
          partidaId: 906,
          asiento: 'AS-SINT-00010',
          lote: '00777001',
          voucher: '00450021',
          autorizacion: '551200',
          fecha: '2026-11-18',
          valor: '80.00',
          perfil: 'TARJETAS DINERS SINTETICO',
          noCoinciden: ['autorizacion', 'fecha', 'valor'],
          cruzadaConOtroVale: true,
        },
      ],
    };
    const { elemento } = await abrir(true, { ...PAGINA, content: [SIN_OTRA, porImporte], totalElements: 2 });

    const [sinOtras, conOtras] = Array.from(elemento.querySelectorAll('.cruce'));
    expect(sinOtras.querySelector('.otras')).toBeNull();
    expect(conOtras.querySelector('.por-que')?.textContent).toContain('se propone la única con el importe del vale');
    expect(conOtras.querySelector('.otras h4')?.textContent).toContain('Otras cuentas por cobrar con el mismo lote y número de vale (2)');
    const filas = Array.from(conOtras.querySelectorAll('.otras tbody tr')).map((fila) =>
      Array.from(fila.querySelectorAll('td')).map((celda) => celda.textContent?.trim()),
    );
    expect(filas[0][0]).toBe('AS-SINT-00009');
    expect(filas[0][4]).toBe('valor');
    expect(filas[0][7]).toBe('No');
    // El lote y el voucher como están en el ERP, para buscarlos en sus cuentas por cobrar (AP-317)
    const cabeceras = Array.from(conOtras.querySelectorAll('.otras thead th')).map((th) => th.textContent?.trim());
    expect(cabeceras.slice(0, 3)).toEqual(['Asiento', 'Lote', 'Vale']);
    expect(filas[1].slice(1, 3)).toEqual(['00777001', '00450021']);
    expect(filas[1][4]).toBe('autorización, fecha y valor');
    expect(filas[1][7]).toBe('Sí');
    const celdasQueDifieren = conOtras.querySelectorAll('.otras tbody tr')[0].querySelectorAll('.difiere');
    expect(celdasQueDifieren.length).toBe(1);
    expect(celdasQueDifieren[0].classList).toContain('importe');
    // Con 0, la línea no se muestra (iteración 2, 1.14)
    expect(conOtras.querySelector('.pie')?.textContent).not.toContain('Se pueden elegir en su lugar');
  });

  it('CP-020-02-10 el contador del encabezado cuenta los propuestos aunque se vean los confirmados', async () => {
    const { http, estable, elemento } = await abrir(true);

    boton(elemento, 'Confirmados').click();
    await estable();
    http
      .expectOne('/api/v1/cortes/7/matches-debiles?estado=CONFIRMADO&page=0&size=50')
      .flush({ ...PAGINA, content: [{ ...SIN_OTRA, estado: 'CONFIRMADO' }], totalElements: 1 });
    await estable();
    http.expectOne('/api/v1/cortes/7/matches-debiles?estado=PROPUESTO&page=0&size=1').flush({ ...PAGINA, totalElements: 2 });
    await estable();

    expect(elemento.querySelector('[role="status"]')?.textContent?.trim()).toBe('2 por revisar');
    expect(casilla(elemento)).toBeNull();
  });

  it('CP-020-02-11 se elige qué cruces confirmar y solo esos se envían', async () => {
    const otroSinCandidata: CrucePropuesto = {
      ...SIN_OTRA,
      matchId: 44,
      vale: { ...SIN_OTRA.vale, transaccionId: 504, voucher: '450024' },
    };
    const { http, estable, elemento } = await abrir(true, {
      ...PAGINA,
      content: [SIN_OTRA, otroSinCandidata, CON_OTRA],
      totalElements: 3,
    });

    const filas = elemento.querySelectorAll('.cruce');
    expect(casilla(filas[2]).disabled).toBe(true);
    casilla(filas[1]).click();
    await estable();
    boton(elemento, 'Confirmar 1 elegido').click();
    await estable();
    boton(document.querySelector('mat-dialog-container') as HTMLElement, 'Confirmar').click();
    await estable();

    expect(http.expectOne('/api/v1/matches/confirmar-lote').request.body).toEqual({ matchIds: [44] });
  });

  it('CP-020-02-12 el diálogo de rechazo (DLG-07) resume el par: los dos lados, la regla y por qué espera', async () => {
    const { estable, elemento } = await abrir(true);

    boton(elemento.querySelectorAll('.cruce')[0], 'Rechazar').click();
    await estable();
    const dialogo = document.querySelector('mat-dialog-container') as HTMLElement;
    const resumen = Object.fromEntries(
      Array.from(dialogo.querySelectorAll('dt')).map((dt) => [dt.textContent?.trim(), dt.nextElementSibling?.textContent?.trim()]),
    );
    expect(resumen['Número de vale']).toBe('450021, lote 777001');
    expect(resumen['Vale']).toBe('17-nov-2026, USD 125,40, autorización 998811');
    expect(resumen['Cuenta por cobrar en el ERP']).toBe('asiento AS-SINT-00003, 17-nov-2026, USD 125,40, autorización 9988117');
    expect(resumen['Regla']).toBe('vale-cxc-por-fecha');
    expect(resumen['Por qué espera a una persona']).toBe('En el ERP tiene otra autorización');
    boton(dialogo, 'Cancelar').click();
    await estable();
  });

  it('CP-058-01-7 un rol que solo consulta ve los cruces, pero no confirmar ni rechazar', async () => {
    const { elemento } = await abrir(false);

    expect(elemento.querySelectorAll('.cruce').length).toBe(2);
    expect(boton(elemento, 'Confirmar')).toBeUndefined();
    expect(boton(elemento, 'Rechazar')).toBeUndefined();
    expect(casilla(elemento)).toBeNull();
  });

  it('CP-RNF070-46 «Se pueden elegir en su lugar» solo aparece cuando hay alguna', async () => {
    const { elemento } = await abrir(true);

    const [sinOtra, conOtra] = Array.from(elemento.querySelectorAll('.cruce'));
    expect(sinOtra.querySelector('.pie')?.textContent).not.toContain('Se pueden elegir en su lugar');
    expect(conOtra.querySelector('.pie')?.textContent?.replace(/\s+/g, ' ')).toContain('Se pueden elegir en su lugar: 1');
  });
});

