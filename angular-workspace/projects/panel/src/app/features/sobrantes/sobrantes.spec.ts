import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { FormControl } from '@angular/forms';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter } from '@angular/router';
import { Pagina, Sobrante } from '../../core/api/contrato';
import { Sesion } from '../../core/sesion/sesion';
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
};

const PAGINA: Pagina<Sobrante> = {
  content: [REGISTRADO, { ...REGISTRADO, id: 8, estado: 'ANULADO' }],
  page: 0,
  size: 50,
  totalElements: 2,
  totalPages: 1,
};

async function abrir(corteId?: string) {
  await TestBed.configureTestingModule({
    imports: [Sobrantes],
    providers: [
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
    expect(filas[0].textContent).toContain('Sin cruce, sin cuenta por cobrar en ningún banco');
    expect(filas[0].textContent).toContain('SOBRANTE LIQ 000123');
    expect(filas[0].textContent).toContain('Registrado');
    expect(filas[1].textContent).toContain('Anulado (devuelto a errores)');
    expect(boton(filas[1], 'Devolver a errores')).toBeUndefined();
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

    (fixture.componentInstance as unknown as { estado: FormControl<string | null> }).estado.setValue('RECLAMADO');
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
