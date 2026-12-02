import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter } from '@angular/router';
import { EstadoDeCuenta, LiquidacionContraEstadoDeCuenta } from '../../core/api/contrato';
import { Sesion } from '../../core/sesion/sesion';
import { EstadoCuenta } from './estado-cuenta';

const PROPUESTA: LiquidacionContraEstadoDeCuenta = {
  liquidacionId: 31,
  numeroLiquidacion: '12387170',
  fechaCorte: '2026-11-24',
  valorEsperado: '2065.12',
  acreditacion: {
    partidaId: 501,
    fecha: '2026-11-26',
    monto: '2065.12',
    concepto: '00000001-DINERS SINTETICO-N2-12387170',
    documento: 'DOC-SINT-0',
    liquidacion5d: '87170',
  },
  diferencia: '0.00',
  resultado: 'PROPUESTA',
  cruceBancarioId: 77,
  fechaPagoReal: null,
};

const VISTA: EstadoDeCuenta = {
  resumen: {
    propuestas: 1,
    confirmadas: 0,
    rechazadas: 0,
    porCruzar: 0,
    conDiferencia: 0,
    colisiones: 1,
    sinAcreditacion: 0,
    pendientesLegitimos: 0,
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
      cruceBancarioId: null,
    },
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

async function abrir(opera: boolean) {
  await TestBed.configureTestingModule({
    imports: [EstadoCuenta],
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      { provide: Sesion, useValue: { tieneRol: () => opera } },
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
  http.expectOne('/api/v1/cortes/7/estado-cuenta').flush(VISTA);
  await estable();
  return { http, estable, elemento: fixture.nativeElement as HTMLElement };
}

function boton(raiz: ParentNode, texto: string): HTMLButtonElement {
  return Array.from(raiz.querySelectorAll('button')).find((candidato) =>
    candidato.textContent?.includes(texto),
  ) as HTMLButtonElement;
}

describe('EstadoCuenta', () => {
  it('CP-041-03-3 muestra cada liquidación con su acreditación y su resultado, y los créditos sin liquidación', async () => {
    const { elemento } = await abrir(true);

    const filas = elemento.querySelectorAll('table')[0].querySelectorAll('tbody tr');
    expect(filas[0].textContent).toContain('Propuesta: confirme o rechace');
    expect(filas[0].textContent).toContain('DOC-SINT-0');
    expect(boton(filas[0], 'Confirmar')).toBeDefined();
    expect(filas[1].textContent).toContain('Varias acreditaciones posibles');
    expect(boton(filas[1], 'Confirmar')).toBeUndefined();
    expect(elemento.querySelectorAll('table')[1].textContent).toContain('TRANSFERENCIA SINTETICA SIN LIQUIDACION');
    expect(elemento.textContent).toContain('Q-98');
  });

  it('CP-041-02-2 confirmar un cruce lo envía y vuelve a leer el estado de cuenta', async () => {
    const { http, estable, elemento } = await abrir(true);

    boton(elemento, 'Confirmar').click();
    await estable();
    http.expectOne('/api/v1/cruces-bancarios/77/confirmar').flush({ ...PROPUESTA, resultado: 'CONFIRMADA' });
    await estable();
    http.expectOne('/api/v1/cortes/7/estado-cuenta').flush(VISTA);
    await estable();

    expect(elemento.textContent).toContain('Liquidación 12387170 conciliada con el banco.');
  });

  it('CP-041-03-4 cruzar propone y rechazar pide el motivo', async () => {
    const { http, estable, elemento } = await abrir(true);

    boton(elemento, 'Cruzar con el estado de cuenta').click();
    await estable();
    http.expectOne('/api/v1/cortes/7/estado-cuenta/cruzar').flush(VISTA.resumen);
    await estable();
    http.expectOne('/api/v1/cortes/7/estado-cuenta').flush(VISTA);
    await estable();
    expect(elemento.textContent).toContain('1 cruce propuesto por confirmar.');
    // El botón se habilita cuando termina de leer otra vez el estado de cuenta
    await estable();
    expect(boton(elemento, 'Rechazar').disabled).toBe(false);

    boton(elemento, 'Rechazar').click();
    await estable();
    const dialogo = document.querySelector('mat-dialog-container') as HTMLElement;
    const motivo = dialogo.querySelector('textarea') as HTMLTextAreaElement;
    motivo.value = 'No es su pago';
    motivo.dispatchEvent(new Event('input'));
    boton(dialogo, 'Rechazar').click();
    await estable();

    const peticion = http.expectOne('/api/v1/cruces-bancarios/77/rechazar');
    expect(peticion.request.body).toEqual({ motivo: 'No es su pago' });
  });

  it('CP-058-01-6 un rol que solo consulta no ve cruzar ni confirmar', async () => {
    const { elemento } = await abrir(false);

    expect(boton(elemento, 'Cruzar con el estado de cuenta')).toBeUndefined();
    expect(boton(elemento, 'Confirmar')).toBeUndefined();
  });
});
