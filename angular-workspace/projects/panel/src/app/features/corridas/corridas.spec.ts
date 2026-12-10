import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CorteDeBanco } from '../../core/api/contrato';
import { Sesion } from '../../core/sesion/sesion';
import { Corridas } from './corridas';

/** Datos sintéticos. */
const CORTE_7: CorteDeBanco = {
  corteId: 7,
  bancoId: 1,
  fechaDesde: '2026-11-11',
  fechaHasta: '2026-11-17',
  estado: 'ABIERTO',
  insumosPorConciliar: 0,
  ultimaCorridaId: null,
  ultimaCorridaEstado: null,
};

async function cortesCon(para: string | undefined, cortes: CorteDeBanco[], operan = true) {
  await TestBed.configureTestingModule({
    imports: [Corridas],
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: Sesion, useValue: { tieneRol: () => operan } },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(Corridas);
  fixture.componentRef.setInput('para', para);
  fixture.detectChanges();
  const http = TestBed.inject(HttpTestingController);
  http.expectOne('/api/v1/bancos').flush([
    { id: 1, codigo: 'diners', nombre: 'Diners Club', esAdquirente: true, esReceptor: false, marcas: [] },
  ]);
  await fixture.whenStable();
  http.expectOne('/api/v1/cortes?bancoId=1').flush(cortes);
  await fixture.whenStable();
  await fixture.whenStable();
  fixture.detectChanges();
  return fixture.nativeElement as HTMLElement;
}

function aviso(elemento: HTMLElement): string | undefined {
  return elemento.querySelector('[role="status"] .nota')?.textContent?.replace(/\s+/g, ' ').trim();
}

function periodo(elemento: HTMLElement): HTMLAnchorElement {
  return elemento.querySelector('tbody a.periodo') as HTMLAnchorElement;
}

describe('Corridas', () => {
  it('CP-RNF070-51 pedida una pantalla del menú sin corte, avisa que falta el corte y su periodo abre esa pantalla', async () => {
    const elemento = await cortesCon('estado-cuenta', [CORTE_7]);
    expect(aviso(elemento)).toBe('Para ver el estado de cuenta, elija primero un corte: pulse su periodo en la tabla.');
    expect(periodo(elemento).getAttribute('href')).toBe('/cortes/7/estado-cuenta');
    expect(periodo(elemento).textContent).toContain(': ver el estado de cuenta');
  });

  it('CP-RNF070-52 sin cortes, el aviso dice que se cargue la liquidación y lleva a la carga; al auditor, sin enlace', async () => {
    const analista = await cortesCon('cruces-propuestos', []);
    expect(aviso(analista)).toBe(
      'Todavía no hay cortes de Diners Club. Para ver los cruces por confirmar, cargue primero la liquidación en Carga de archivos: con ella se crea el corte.',
    );
    expect(analista.querySelector('.nota a')?.getAttribute('href')).toBe('/carga');

    TestBed.resetTestingModule();
    const auditor = await cortesCon('errores', [], false);
    expect(aviso(auditor)).toBe(
      'Todavía no hay cortes de Diners Club. Para ver los errores, primero hay que cargar la liquidación: con ella se crea el corte.',
    );
    expect(auditor.querySelector('.nota a')).toBeNull();
  });

  it('CP-RNF070-53 sin pantalla pedida, o con una que no existe, no hay aviso y el periodo lleva al corte', async () => {
    const sinPedido = await cortesCon(undefined, [CORTE_7]);
    expect(aviso(sinPedido)).toBeUndefined();
    expect(periodo(sinPedido).getAttribute('href')).toBe('/cortes/7');

    TestBed.resetTestingModule();
    const desconocida = await cortesCon('constructor', [CORTE_7]);
    expect(aviso(desconocida)).toBeUndefined();
    expect(periodo(desconocida).getAttribute('href')).toBe('/cortes/7');
  });
});
