import { CorteActual } from '../corte/corte-actual';
import { Provider, signal } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter, Router } from '@angular/router';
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
  observacion: null,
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

async function abrir(opera: boolean, primera: Pagina<CrucePropuesto> = PAGINA, otros: Provider[] = []) {
  await TestBed.configureTestingModule({
    imports: [CrucesPropuestos],
    providers: [
      ...otros,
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
  // El total de los otros estados, para sus tarjetas (UXC-27)
  for (const total of http.match((peticion) => peticion.urlWithParams.endsWith('size=1'))) {
    total.flush({ ...PAGINA, content: [], totalElements: 0 });
  }
  await new Promise((listo) => setTimeout(listo, 0));
  await estable();
  return { http, estable, elemento: fixture.nativeElement as HTMLElement };
}

/** Abre la comparación de cada cruce: cerrado solo muestra el vale y en qué no coincide (UXS-09). */
async function desplegarTodos(elemento: HTMLElement, estable: () => Promise<void>): Promise<void> {
  elemento.querySelectorAll<HTMLButtonElement>('button.desplegar').forEach((desplegar) => desplegar.click());
  await estable();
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
    const { elemento, estable } = await abrir(true);
    const desplegar = elemento.querySelector('button.desplegar') as HTMLButtonElement;
    expect(desplegar.getAttribute('aria-expanded')).toBe('false');
    // Cerrado, el dato que no coincide con sus dos valores en una línea (UXI-24; F31, AP-489)
    const distinto = elemento.querySelector('.cruce .distinto') as HTMLElement;
    expect(distinto.textContent?.replace(/\s+/g, ' ').trim()).toBe(
      'Autorización: 998811 en el vale · 9988117 en el ERP, no coincide',
    );
    expect(elemento.querySelector('.por-que')).toBeNull();
    await desplegarTodos(elemento, estable);
    expect(desplegar.getAttribute('aria-expanded')).toBe('true');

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
    // El comparador común: lo que no coincide va primero (UXC-26)
    const comparacion = Array.from(filas[0].querySelectorAll('conc-comparador tbody tr'));
    const autorizacion = comparacion[0] as HTMLElement;
    expect(autorizacion.querySelector('th')?.textContent?.trim()).toBe('Autorización');
    expect(autorizacion.classList).toContain('no-coincide');
    expect(autorizacion.querySelectorAll('td')[1].textContent?.trim()).toBe('9988117');
    expect(autorizacion.querySelector('.resultado')?.textContent?.trim()).toBe('No coincide');
    expect(filas[0].querySelectorAll('conc-comparador .resultado .coincide').length).toBe(4);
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

  it('CP-RNF070-209 la ventana dice el vale arriba, lo que no coincide en palabras y en Peligro, y toda la fila elige (F6 y F8, AP-476)', async () => {
    const { http, estable, elemento } = await abrir(true);

    boton(elemento, 'Elegir otra').click();
    await estable();
    http.expectOne('/api/v1/matches/42/candidatas').flush({ candidatas: CANDIDATAS });
    await estable();
    const dialogo = document.querySelector('mat-dialog-container') as HTMLElement;
    expect(dialogo.querySelector('.sobretitulo')?.textContent).toMatch(/^Vale \S+ · USD [\d.,]+ · lote \S+$/);
    const filas = dialogo.querySelectorAll<HTMLTableRowElement>('tbody tr');
    expect(Array.from(filas).map((fila) => fila.querySelector('.no-coincide')?.textContent?.trim())).toEqual([
      'autorización',
      'autorización y fecha',
    ]);
    expect(dialogo.querySelectorAll('mat-radio-button').length).toBe(CANDIDATAS.length);
    expect(filas[0].classList).toContain('elegida');

    (filas[1].querySelector('td:last-child') as HTMLElement).click();
    await estable();
    expect(filas[1].classList).toContain('elegida');
    expect(filas[0].classList).not.toContain('elegida');
    expect((filas[1].querySelector('input[type="radio"]') as HTMLInputElement).checked).toBe(true);
    boton(dialogo, 'Cruzar con la elegida').click();
    await estable();
    expect(http.expectOne('/api/v1/matches/42/confirmar').request.body).toEqual({ partidaElegidaId: 950 });
  });

  it('CP-RNF070-225 las candidatas van en tabla financiera, los códigos en monoespaciada y, si todo coincide, «Coincide en todo» (F43, AP-485)', async () => {
    const { http, estable, elemento } = await abrir(true);

    boton(elemento, 'Elegir otra').click();
    await estable();
    http.expectOne('/api/v1/matches/42/candidatas').flush({ candidatas: [{ ...CANDIDATAS[1], noCoinciden: [] }, CANDIDATAS[0]] });
    await estable();
    const dialogo = document.querySelector('mat-dialog-container') as HTMLElement;
    const tabla = dialogo.querySelector('.caja-tabla > table') as HTMLTableElement;
    expect(tabla.classList).toContain('tabla--financiera');
    const primera = tabla.querySelectorAll('tbody tr')[0];
    expect(primera.querySelector('td:nth-child(2) .mono')?.textContent).toBe('AS-SINT-00021');
    expect(primera.querySelector('td:nth-child(4)')?.classList).toContain('mono');
    expect(primera.querySelector('.coincide')?.textContent?.trim()).toBe('Coincide en todo');
    expect(dialogo.textContent).not.toContain('Nada');
  });

  it('CP-RNF070-203 «Elegir otra» abre la ventana enseguida y carga dentro; si falla, el error va en la ventana con «Volver a intentar» (F7, AP-476)', async () => {
    const { http, estable, elemento } = await abrir(true);

    boton(elemento, 'Elegir otra').click();
    await estable();
    const dialogo = document.querySelector('mat-dialog-container') as HTMLElement;
    expect(dialogo.querySelector('conc-cargando')).not.toBeNull();
    // Mientras cargan, «Cruzar» no responde y dice por qué (F44, AP-485)
    const cruzar = boton(dialogo, 'Cruzar con la elegida');
    expect(cruzar.getAttribute('aria-disabled')).toBe('true');
    expect(document.getElementById(cruzar.getAttribute('aria-describedby') ?? '')?.textContent).toContain(
      'cuando lleguen las cuentas por cobrar',
    );

    http.expectOne('/api/v1/matches/42/candidatas').flush('', { status: 503, statusText: 'Service Unavailable' });
    await estable();
    expect(dialogo.querySelector('conc-diagnostico')?.textContent).toContain('El servidor no pudo responder.');
    expect(elemento.querySelector('conc-diagnostico')).toBeNull();
    // Si fallan, no se ofrece: la acción es «Volver a intentar»
    expect(boton(dialogo, 'Cruzar con la elegida')).toBeUndefined();

    boton(dialogo, 'Volver a intentar').click();
    await estable();
    http.expectOne('/api/v1/matches/42/candidatas').flush({ candidatas: CANDIDATAS });
    await estable();
    expect(dialogo.querySelectorAll('input[type="radio"]').length).toBe(CANDIDATAS.length);
    expect(boton(dialogo, 'Cruzar con la elegida').getAttribute('aria-disabled')).not.toBe('true');
    expect(boton(dialogo, 'Cruzar con la elegida').hasAttribute('aria-describedby')).toBe(false);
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

    expect(boton(elemento, 'Confirmar los elegidos')).toBeUndefined();
    casilla(elemento.querySelector('.elegir-todos') as HTMLElement).click();
    await estable();
    // La barra de la selección (UXC-07)
    expect(elemento.querySelector('conc-barra-de-seleccion')?.textContent).toContain('1 elegido');
    boton(elemento, 'Confirmar los elegidos').click();
    await estable();
    boton(document.querySelector('mat-dialog-container') as HTMLElement, 'Confirmar').click();
    await estable();
    const peticion = http.expectOne('/api/v1/matches/confirmar-lote');
    expect(peticion.request.body).toEqual({ matchIds: [41] });
    peticion.flush({
      confirmados: [],
      rechazados: [{ matchId: 41, quePaso: 'No se confirmó', porQue: 'El cruce 41 ya no está propuesto' }],
    });
    await new Promise((listo) => setTimeout(listo, 0));
    http.expectOne(LISTA).flush(PAGINA);
    await new Promise((listo) => setTimeout(listo, 0));
    await estable();

    // El resultado del lote, cruce por cruce (UXC-29)
    const resultado = elemento.querySelector('conc-resultado-de-lote') as HTMLElement;
    expect(resultado.textContent).toContain('Cruces confirmados: 0 de 1');
    expect(resultado.textContent).toContain('Vale 450021: El cruce 41 ya no está propuesto');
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
    expect(fila.querySelector('.distinto')?.textContent).toContain('Hay otra cuenta por cobrar con otro importe');
    await desplegarTodos(elemento, estable);
    expect(fila.textContent).toContain('En el ERP hay otra cuenta por cobrar con el mismo lote, número de vale y autorización, pero con otro importe; se propone la única con el importe del vale');
    expect(boton(fila, 'Elegir otra')).toBeUndefined();
    expect(casilla(fila).getAttribute('aria-disabled')).toBe('true');
    // Y dice por qué (UXV-16)
    expect(document.getElementById(casilla(fila).getAttribute('aria-describedby') ?? '')?.textContent).toContain('de uno en uno');
    expect(casilla(elemento.querySelectorAll('.cruce')[0]).getAttribute('aria-disabled')).not.toBe('true');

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
    const { elemento, estable } = await abrir(true, { ...PAGINA, content, totalElements: 3 });
    await desplegarTodos(elemento, estable);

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
    const { elemento, estable } = await abrir(true, { ...PAGINA, content: [SIN_OTRA, porImporte], totalElements: 2 });
    await desplegarTodos(elemento, estable);

    const [sinOtras, conOtras] = Array.from(elemento.querySelectorAll('.cruce'));
    expect(sinOtras.querySelector('.otras')).toBeNull();
    expect(conOtras.querySelector('.por-que')?.textContent).toContain('se propone la única con el importe del vale');
    expect(conOtras.querySelector('.otras h3')?.textContent).toContain('Otras cuentas por cobrar con el mismo lote y número de vale (2)');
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

  it('CP-RNF070-124 los estados son tarjetas de grupo con el total del servidor de cada uno', async () => {
    const { elemento } = await abrir(true);
    const tarjetas = Array.from(elemento.querySelectorAll('conc-tarjetas-de-grupo button'));
    expect(tarjetas.map((tarjeta) => tarjeta.querySelector('.cantidad')?.textContent?.trim())).toEqual(['2', '0', '0', '0']);
    expect(tarjetas[0].getAttribute('aria-pressed')).toBe('true');
    expect(tarjetas[0].classList).toContain('pide-accion');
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

  it('CP-020-02-15 «Conciliados con observación» muestra el motivo, que lo concilió el motor y ninguna acción (AP-542)', async () => {
    const { http, estable, elemento } = await abrir(true);
    const motivo = 'La autorización no coincide (998811 en el vale, 9988117 en el ERP). Lote, voucher, valor y fecha sí coinciden.';

    boton(elemento, 'Conciliados con observación').click();
    await estable();
    http
      .expectOne('/api/v1/cortes/7/matches-debiles?estado=OBSERVADO&page=0&size=50')
      .flush({ ...PAGINA, content: [{ ...SIN_OTRA, estado: 'CONFIRMADO', observacion: motivo }], totalElements: 1 });
    await estable();

    const cruce = elemento.querySelector('.cruce') as HTMLElement;
    expect(cruce.querySelector('.distinto')?.textContent?.trim()).toBe(motivo);
    expect(cruce.textContent).toContain('Confirmado por el motor');
    expect(cruce.textContent).not.toContain('por una persona');
    expect(cruce.querySelector('.acciones, input')).toBeNull();
    expect(elemento.textContent).toContain('entran en el archivo para el ERP');
    await desplegarTodos(elemento, estable);
    expect(cruce.querySelector('.por-que')).toBeNull();
    expect(cruce.querySelector('conc-comparador tbody tr.no-coincide th')?.textContent?.trim()).toBe('Autorización');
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
    expect(casilla(filas[2]).getAttribute('aria-disabled')).toBe('true');
    casilla(filas[1]).click();
    await estable();
    boton(elemento, 'Confirmar los elegidos').click();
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
    // El vale, en el encabezado y en el título (F8, AP-476)
    expect(dialogo.querySelector('h2')?.textContent?.trim()).toBe('Rechazar el cruce del vale 450021');
    expect(dialogo.querySelector('.sobretitulo')?.textContent?.trim()).toBe('Vale 450021 · USD 125,40');
    // El par, en las líneas del diálogo común con justificación (UXC-10)
    const resumen = Array.from(dialogo.querySelectorAll('.objeto li')).map((li) => li.textContent?.trim());
    expect(resumen).toContain('Número de vale: 450021, lote 777001');
    expect(resumen).toContain('Vale: 17-nov-2026, USD 125,40, autorización 998811');
    expect(resumen).toContain('Cuenta por cobrar en el ERP: asiento AS-SINT-00003, 17-nov-2026, USD 125,40, autorización 9988117');
    expect(resumen).toContain('Regla del pack: vale-cxc-por-fecha');
    expect(resumen).toContain('Por qué espera a una persona: En el ERP tiene otra autorización');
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

describe('CrucesPropuestos: el rediseño (UXS-09; incremento 5b)', () => {
  it('CP-RNF070-121 el estado elegido va a la dirección (UXD-24)', async () => {
    const { http, estable, elemento } = await abrir(true);
    boton(elemento.querySelector('conc-tarjetas-de-grupo') as HTMLElement, 'Confirmados').click();
    await estable();
    http.expectOne('/api/v1/cortes/7/matches-debiles?estado=CONFIRMADO&page=0&size=50').flush({ ...PAGINA, content: [] });
    await estable();
    http.expectOne('/api/v1/cortes/7/matches-debiles?estado=PROPUESTO&page=0&size=1').flush(PAGINA);
    await estable();
    expect(TestBed.inject(Router).url).toContain('estado=CONFIRMADO');
  });

  it('CP-RNF070-122 si confirmar un cruce falla, el error se explica junto a él', async () => {
    const { http, estable, elemento } = await abrir(true);
    boton(elemento.querySelectorAll('.cruce')[0], 'Confirmar').click();
    http.expectOne('/api/v1/matches/41/confirmar').flush(
      { title: 'Conflicto', quePaso: 'Otra persona ya decidió este cruce.' },
      { status: 409, statusText: 'Conflicto' },
    );
    await new Promise((listo) => setTimeout(listo, 0));
    await estable();

    const cruce = elemento.querySelector('li[data-cruce="41"]') as HTMLElement;
    expect(cruce.querySelector('.error-del-cruce')?.textContent).toContain('Otra persona ya decidió este cruce.');
  });
});

describe('CrucesPropuestos: con el corte cerrado', () => {
  it('CP-RNF070-324 los cruces solo se consultan: sin casillas, «Confirmar» ni «Rechazar» (F46)', async () => {
    const { elemento } = await abrir(true, PAGINA, [{ provide: CorteActual, useValue: { corte: signal({ estado: 'CERRADO', etapas: { conciliada: true } }) } }]);
    expect(elemento.textContent).toContain('Corte cerrado: solo consulta.');
    expect(elemento.querySelectorAll('.cruce').length).toBeGreaterThan(0);
    expect(elemento.querySelector('.cruce input, .cruce .acciones')).toBeNull();
  });
});
