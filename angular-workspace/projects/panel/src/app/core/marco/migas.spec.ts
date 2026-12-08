import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { Migas } from './migas';

@Component({ template: '' })
class Vacia {}

const CORTE_7 = { corteId: 7, bancoId: 3, fechaDesde: '2026-11-11', fechaHasta: '2026-11-17' };
const BANCOS = [{ id: 3, codigo: 'diners', nombre: 'Diners Club', esAdquirente: true, esReceptor: false, marcas: [] }];

let fixture: ComponentFixture<Migas>;
let http: HttpTestingController;

beforeEach(async () => {
  await TestBed.configureTestingModule({
    imports: [Migas],
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([
        { path: 'dashboard', title: 'Inicio', component: Vacia },
        { path: 'cortes/:corteId', title: 'Corte', data: { modulo: 'Conciliación' }, component: Vacia },
        { path: 'errores/:corteId', title: 'Errores del corte', data: { modulo: 'Conciliación' }, component: Vacia },
        {
          path: 'cortes/:corteId/estado-cuenta',
          title: 'Estado de cuenta',
          data: { modulo: 'Conciliación' },
          component: Vacia,
        },
        { path: 'historico', title: 'Histórico', data: { modulo: 'Consulta y salidas' }, component: Vacia },
      ]),
    ],
  }).compileComponents();
  fixture = TestBed.createComponent(Migas);
  http = TestBed.inject(HttpTestingController);
});

afterEach(() => http.verify());

async function ir(url: string): Promise<void> {
  await TestBed.inject(Router).navigateByUrl(url);
  fixture.detectChanges();
  await fixture.whenStable();
}

function migas(): string[] {
  fixture.detectChanges();
  return Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('li')).map((li) => li.textContent?.trim() ?? '');
}

function responderElCorte(): void {
  http.expectOne('/api/v1/cortes/7').flush(CORTE_7);
  http.expectOne('/api/v1/bancos').flush(BANCOS);
}

describe('Migas (CUI-33)', () => {
  it('una pantalla de un corte nombra al liquidador y las fechas del corte, y lleva al corte', async () => {
    await ir('/errores/7');
    responderElCorte();
    expect(migas()).toEqual(['Inicio', 'Diners Club', 'Corte del 11-nov-2026 al 17-nov-2026', 'Errores del corte']);
    const enlace = (fixture.nativeElement as HTMLElement).querySelector('a[href="/cortes/7"]');
    expect(enlace?.textContent?.trim()).toBe('Corte del 11-nov-2026 al 17-nov-2026');
  });

  it('en el propio corte, el corte es la última miga', async () => {
    await ir('/cortes/7');
    responderElCorte();
    expect(migas()).toEqual(['Inicio', 'Diners Club', 'Corte del 11-nov-2026 al 17-nov-2026']);
  });

  it('mientras llega el corte, o si no llega, se queda el módulo y el número del corte', async () => {
    await ir('/errores/7');
    expect(migas()).toEqual(['Inicio', 'Conciliación', 'Corte 7', 'Errores del corte']);
    http.expectOne('/api/v1/cortes/7').flush(null, { status: 500, statusText: 'Error' });
    http.expectOne('/api/v1/bancos').flush(BANCOS);
    expect(migas()).toEqual(['Inicio', 'Conciliación', 'Corte 7', 'Errores del corte']);
  });

  it('el mismo corte se pide una sola vez, aunque se cambie de pantalla', async () => {
    await ir('/errores/7');
    responderElCorte();
    await ir('/cortes/7/estado-cuenta');
    http.expectNone('/api/v1/cortes/7');
    expect(migas()).toEqual(['Inicio', 'Diners Club', 'Corte del 11-nov-2026 al 17-nov-2026', 'Estado de cuenta']);
  });

  it('una pantalla sin corte va directa a su título, sin pedir nada', async () => {
    await ir('/historico');
    expect(migas()).toEqual(['Inicio', 'Consulta y salidas', 'Histórico']);
  });

  it('el tablero no lleva migas', async () => {
    await ir('/dashboard');
    expect(migas()).toEqual([]);
  });
});
