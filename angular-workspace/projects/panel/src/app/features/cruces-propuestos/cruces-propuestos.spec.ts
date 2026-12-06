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

function boton(raiz: ParentNode, texto: string): HTMLButtonElement {
  return Array.from(raiz.querySelectorAll('button')).find((candidato) =>
    candidato.textContent?.includes(texto),
  ) as HTMLButtonElement;
}

describe('CrucesPropuestos', () => {
  it('CP-020-02-6 muestra cada cruce propuesto con las dos autorizaciones, lo que no coincide y sus acciones', async () => {
    const { elemento } = await abrir(true);

    const filas = elemento.querySelectorAll('tbody tr');
    expect(filas.length).toBe(2);
    expect(filas[0].textContent).toContain('998811');
    expect(filas[0].textContent).toContain('9988117');
    expect(filas[0].textContent).toContain('En el ERP tiene otra autorización');
    expect(filas[0].textContent).toContain('Por confirmar');
    expect(boton(filas[0], 'Confirmar')).toBeDefined();
    expect(boton(filas[0], 'Elegir otra')).toBeUndefined();
    expect(boton(filas[1], 'Elegir otra')).toBeDefined();
    expect(elemento.textContent).toContain('no se modifican');
  });

  it('CP-020-02-7 confirmar un cruce lo envía sin cambiar nada más y vuelve a leer la lista', async () => {
    const { http, estable, elemento } = await abrir(true);

    boton(elemento.querySelectorAll('tbody tr')[0], 'Confirmar').click();
    await estable();
    const peticion = http.expectOne('/api/v1/matches/41/confirmar');
    expect(peticion.request.body).toEqual({});
    peticion.flush({ estado: 'CONFIRMADO', confirmadoPor: 'Prueba ANALISTA', confirmadoAt: '2026-12-06T15:00:00Z' });
    await estable();
    http.expectOne(LISTA).flush({ ...PAGINA, content: [CON_OTRA], totalElements: 1 });
    await estable();

    expect(document.body.textContent).toContain('Cruce del voucher 450021 confirmado.');
    expect(elemento.querySelectorAll('tbody tr').length).toBe(1);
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

    boton(elemento.querySelectorAll('tbody tr')[0], 'Rechazar').click();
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

    boton(elemento, 'Confirmar los 1 sin otra candidata').click();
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
    };
    const { http, estable, elemento } = await abrir(true, { ...PAGINA, content: [SIN_OTRA, porImporte], totalElements: 2 });

    const fila = elemento.querySelectorAll('tbody tr')[1];
    expect(fila.textContent).toContain('Otra cuenta por cobrar tiene su lote, su voucher y su autorización, con otro importe');
    expect(boton(fila, 'Elegir otra')).toBeUndefined();
    expect(boton(elemento, 'Confirmar los 1 sin otra candidata')).toBeDefined();

    boton(fila, 'Confirmar').click();
    await estable();
    expect(http.expectOne('/api/v1/matches/43/confirmar').request.body).toEqual({});
  });

  it('CP-058-01-7 un rol que solo consulta ve los cruces, pero no confirmar ni rechazar', async () => {
    const { elemento } = await abrir(false);

    expect(elemento.querySelectorAll('tbody tr').length).toBe(2);
    expect(boton(elemento, 'Confirmar')).toBeUndefined();
    expect(boton(elemento, 'Rechazar')).toBeUndefined();
  });
});
