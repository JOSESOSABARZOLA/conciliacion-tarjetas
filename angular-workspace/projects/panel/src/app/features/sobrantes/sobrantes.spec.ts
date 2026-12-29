import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Provider, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormControl } from '@angular/forms';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter, Router } from '@angular/router';
import { Pagina, Sobrante } from '../../core/api/contrato';
import { Sesion } from '../../core/sesion/sesion';
import { CorteActual } from '../corte/corte-actual';
import { Sobrantes } from './sobrantes';

const REGISTRADO: Sobrante = {
  id: 9,
  fecha: '2026-12-01',
  valor: '125.40',
  bancoLiquidador: 'Diners Club',
  textoTransaccion: 'SOBRANTE LIQ 000123 LOTE 0007 2026-11-25 AUT A1B2C3',
  verificacion: { sinCruce: true, sinCuentaPorCobrar: true, sinPropuestaDebil: true },
  estado: 'REGISTRADO',
  numeroDiarioAx: null,
  transaccionId: 51,
  corteId: 7,
  estadoCorte: 'ABIERTO',
};

const PAGINA: Pagina<Sobrante> = {
  content: [REGISTRADO, { ...REGISTRADO, id: 8, estado: 'ANULADO' }],
  page: 0,
  size: 50,
  totalElements: 2,
  totalPages: 1,
};

async function abrir(corteId?: string, otros: Provider[] = []) {
  await TestBed.configureTestingModule({
    imports: [Sobrantes],
    providers: [
      ...otros,
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      { provide: Sesion, useValue: { tieneRol: () => true } },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(Sobrantes);
  if (corteId) {
    fixture.componentRef.setInput('corteId', corteId);
  }
  fixture.detectChanges();
  const http = TestBed.inject(HttpTestingController);
  const estable = async (): Promise<void> => {
    await fixture.whenStable();
    fixture.detectChanges();
  };
  return { fixture, http, estable, elemento: fixture.nativeElement as HTMLElement };
}

function boton(raiz: ParentNode, texto: string): HTMLButtonElement {
  return Array.from(raiz.querySelectorAll('button')).find((candidato) =>
    candidato.textContent?.includes(texto),
  ) as HTMLButtonElement;
}

describe('Sobrantes', () => {
  it('CP-040-01-2 lista los sobrantes del corte con su verificación, su texto contable y su estado', async () => {
    const { http, estable, elemento } = await abrir('7');

    const peticion = http.expectOne((otra) => otra.url === '/api/v1/sobrantes');
    expect(peticion.request.params.get('corteId')).toBe('7');
    peticion.flush(PAGINA);
    await estable();

    const filas = elemento.querySelectorAll('tbody tr');
    expect(filas[0].textContent).toContain('Sin cruce, sin cuenta por cobrar en ningún liquidador');
    expect(filas[0].textContent).toContain('SOBRANTE LIQ 000123');
    expect(filas[0].textContent).toContain('Registrado');
    expect(filas[1].textContent).toContain('Anulado (devuelto a errores)');
    expect(boton(filas[1], 'Devolver a errores')).toBeUndefined();
  });

  it('CP-RNF070-141 la casilla de un sobrante que no se puede elegir dice por qué, a la vista, y la fila elegida se resalta (F12, F13)', async () => {
    const { http, estable, elemento } = await abrir('7');
    http.expectOne((otra) => otra.url === '/api/v1/sobrantes').flush(PAGINA);
    await estable();

    const [registrado, anulado] = Array.from(elemento.querySelectorAll('tbody tr'));
    const casilla = anulado.querySelector('input[type="checkbox"]') as HTMLInputElement;
    expect(casilla.getAttribute('aria-disabled')).toBe('true');
    const motivo = document.getElementById(casilla.getAttribute('aria-describedby') ?? '');
    expect(motivo?.textContent).toBe('Solo se elige si está registrado.');
    expect(motivo?.classList).not.toContain('solo-lector');
    casilla.click();
    await estable();
    expect(anulado.classList).not.toContain('elegida');
    expect(registrado.classList).not.toContain('elegida');
    (registrado.querySelector('input[type="checkbox"]') as HTMLInputElement).click();
    await estable();
    expect(registrado.classList).toContain('elegida');
  });

  it('CP-RNF070-331 el texto contable lleva a su vale, y el de un corte cerrado no se elige ni se devuelve, y dice por qué (F4, F46)', async () => {
    const { http, estable, elemento } = await abrir();
    http.expectOne((otra) => otra.url === '/api/v1/sobrantes').flush({
      ...PAGINA,
      content: [REGISTRADO, { ...REGISTRADO, id: 7, transaccionId: 52, corteId: 6, estadoCorte: 'CERRADO' }, { ...REGISTRADO, id: 6, corteId: null, estadoCorte: null }],
    });
    await estable();

    const [abierto, cerrado, sinCorte] = Array.from(elemento.querySelectorAll('tbody tr'));
    expect(abierto.querySelector('a')?.getAttribute('href')).toBe('/cortes/7/vales/51');
    expect(abierto.querySelector('a')?.textContent).toContain('Ver vale: SOBRANTE LIQ 000123');
    expect(boton(abierto, 'Devolver a errores')).toBeDefined();
    expect(cerrado.querySelector('a')?.getAttribute('href')).toBe('/cortes/6/vales/52');
    expect(boton(cerrado, 'Devolver a errores')).toBeUndefined();
    const casilla = cerrado.querySelector('input[type="checkbox"]') as HTMLInputElement;
    expect(casilla.getAttribute('aria-disabled')).toBe('true');
    expect(document.getElementById(casilla.getAttribute('aria-describedby') ?? '')?.textContent).toBe('Su corte está cerrado.');
    expect(sinCorte.querySelector('a')).toBeNull();
    expect(sinCorte.textContent).toContain('SOBRANTE LIQ 000123');
  });

  it('CP-039-02-3 devolver a errores pide el motivo y avisa el error nuevo', async () => {
    const { http, estable, elemento } = await abrir();
    http.expectOne((otra) => otra.url === '/api/v1/sobrantes').flush(PAGINA);
    await estable();

    boton(elemento.querySelector('tbody tr') as HTMLElement, 'Devolver a errores').click();
    await estable();
    const dialogo = document.querySelector('mat-dialog-container') as HTMLElement;
    const motivo = dialogo.querySelector('textarea') as HTMLTextAreaElement;
    motivo.value = 'Caja encontró el registro';
    motivo.dispatchEvent(new Event('input'));
    boton(dialogo, 'Devolver').click();
    await estable();

    const peticion = http.expectOne('/api/v1/sobrantes/9/devolver-a-errores');
    expect(peticion.request.body).toEqual({ motivo: 'Caja encontró el registro' });
    peticion.flush({ id: 44 });
    await estable();
    await new Promise((listo) => setTimeout(listo, 0));
    http.expectOne((otra) => otra.url === '/api/v1/sobrantes').flush(PAGINA);
    await estable();
    expect(document.body.textContent).toContain('El sobrante volvió a errores como el error 44.');
  });

  it('CP-RNF070-35 sin sobrantes dice qué aparecería ahí; con un estado elegido, que el filtro no encuentra nada y ofrece limpiarlo', async () => {
    const vacia = { content: [], page: 0, size: 50, totalElements: 0, totalPages: 0 };
    const { fixture, http, estable, elemento } = await abrir('7');
    http.expectOne((otra) => otra.url === '/api/v1/sobrantes').flush(vacia);
    await estable();

    let vacio = elemento.querySelector('conc-estado-vacio') as HTMLElement;
    expect(vacio.querySelector('.titulo')?.textContent).toBe('Este corte no tiene sobrantes');
    expect(vacio.querySelector('.detalle')?.textContent).toContain('Aparecen aquí los vales que el liquidador pagó');
    expect(vacio.textContent).not.toContain('filtros');

    (fixture.componentInstance as unknown as { estado: FormControl<string> }).estado.setValue('RECLAMADO');
    http.expectOne((otra) => otra.url === '/api/v1/sobrantes' && otra.params.get('estado') === 'RECLAMADO').flush(vacia);
    await estable();

    vacio = elemento.querySelector('conc-estado-vacio') as HTMLElement;
    expect(vacio.querySelector('.titulo')?.textContent).toBe('Ningún sobrante coincide con los filtros');
    expect(vacio.querySelector('.detalle')?.textContent).toMatch(/^Estado «.+»$/);
    boton(vacio, 'Limpiar filtros').click();
    const sinFiltro = http.expectOne((otra) => otra.url === '/api/v1/sobrantes');
    expect(sinFiltro.request.params.has('estado')).toBe(false);
  });
});

describe('Sobrantes: el rediseño (UXS-11; incremento 5c)', () => {
  const OTRO: Sobrante = { ...REGISTRADO, id: 10, valor: '48.00', fecha: '2026-12-02' };

  it('CP-RNF070-319 derivar está deshabilitado y dice por qué: el servidor todavía no guarda nada (F44)', async () => {
    const { http, estable, elemento } = await abrir('7');
    http.expectOne((otra) => otra.url === '/api/v1/sobrantes').flush({ ...PAGINA, content: [REGISTRADO, OTRO], totalElements: 2 });
    await estable();

    elemento.querySelectorAll<HTMLInputElement>('tbody input[type="checkbox"]').forEach((casilla) => casilla.click());
    await estable();
    // La barra de la selección, anunciada (UXC-07)
    expect(elemento.querySelector('conc-barra-de-seleccion [role="status"]')?.textContent).toContain('2');
    const derivar = boton(elemento.querySelector('conc-barra-de-seleccion') as HTMLElement, 'Derivar a otras cuentas por pagar');
    expect(derivar.getAttribute('aria-disabled')).toBe('true');
    const motivo = elemento.querySelector(`#${derivar.getAttribute('aria-describedby')}`);
    expect(motivo?.textContent).toContain('Aún no se pueden derivar a otras cuentas por pagar');
    expect(motivo?.textContent).toContain('su corte no se puede');
    derivar.click();
    await estable();
    expect(document.querySelector('mat-dialog-container')).toBeNull();
    http.expectNone('/api/v1/sobrantes/derivar');
  });

  it('CP-RNF070-320 al devolver un sobrante se vuelve a pedir el corte, para los contadores de las pestañas (F51)', async () => {
    const recargar = vi.fn(() => Promise.resolve(null));
    const { http, estable, elemento } = await abrir('7', [
      { provide: CorteActual, useValue: { corte: signal({ estado: 'ABIERTO' }), recargar } },
    ]);
    http.expectOne((otra) => otra.url === '/api/v1/sobrantes').flush(PAGINA);
    await estable();
    boton(elemento.querySelector('tbody tr') as HTMLElement, 'Devolver a errores').click();
    await estable();
    const dialogo = document.querySelector('mat-dialog-container') as HTMLElement;
    const motivo = dialogo.querySelector('textarea') as HTMLTextAreaElement;
    motivo.value = 'Caja encontró el registro';
    motivo.dispatchEvent(new Event('input'));
    expect(recargar).not.toHaveBeenCalled();
    boton(dialogo, 'Devolver').click();
    await estable();
    http.expectOne('/api/v1/sobrantes/9/devolver-a-errores').flush({ id: 44 });
    await new Promise((listo) => setTimeout(listo, 0));
    expect(recargar).toHaveBeenCalledTimes(1);
  });

  it('CP-RNF070-321 con el corte cerrado, los sobrantes solo se consultan (F46)', async () => {
    const { http, estable, elemento } = await abrir('7', [{ provide: CorteActual, useValue: { corte: signal({ estado: 'CERRADO' }) } }]);
    http.expectOne((otra) => otra.url === '/api/v1/sobrantes').flush(PAGINA);
    await estable();
    expect(elemento.textContent).toContain('Corte cerrado: solo consulta.');
    expect(elemento.querySelectorAll('tbody tr')).toHaveLength(2);
    expect(elemento.querySelector('tbody button, tbody input')).toBeNull();
    expect(elemento.querySelector('#motivo-derivar')).toBeNull();
  });

  it('CP-RNF070-126 el estado elegido va a la dirección, junto al corte (UXD-24)', async () => {
    const { fixture, http, estable } = await abrir('7');
    http.expectOne((otra) => otra.url === '/api/v1/sobrantes').flush(PAGINA);
    await estable();

    (fixture.componentInstance as unknown as { estado: FormControl<string> }).estado.setValue('RECLAMADO');
    http.expectOne((otra) => otra.url === '/api/v1/sobrantes' && otra.params.get('estado') === 'RECLAMADO').flush(PAGINA);
    await estable();
    expect(TestBed.inject(Router).url).toContain('estado=RECLAMADO');
  });
});

