import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Title } from '@angular/platform-browser';
import { provideRouter, TitleStrategy } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { CorteConocido, CortesConocidos } from './cortes-conocidos';
import { tituloDeLaPagina, TituloDeLaPagina } from './titulo-de-la-pagina';

@Component({ template: '' })
class Vacia {}

const CORTE: CorteConocido = { liquidador: 'Liquidador A', fechaDesde: '2026-11-11', fechaHasta: '2026-11-17' };

describe('Título de la pestaña del navegador (NAV-6; UXA-04)', () => {
  it('CP-RNF070-81 lleva la pantalla, el liquidador y el corte, y el nombre de la aplicación', () => {
    expect(tituloDeLaPagina('Errores', CORTE)).toBe('Errores · Liquidador A · corte del 11 al 17-nov-2026 · Conciliación de tarjetas');
    expect(tituloDeLaPagina('Histórico', undefined)).toBe('Histórico · Conciliación de tarjetas');
    expect(tituloDeLaPagina(undefined, undefined)).toBe('Conciliación de tarjetas');
  });

  it('CP-RNF070-81 en una pantalla de un corte, el título se completa cuando llegan el liquidador y las fechas', async () => {
    const conocido: { corte?: CorteConocido } = {};
    const pedir = vi.fn();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'errores/:corteId', title: 'Errores', component: Vacia },
          { path: 'historico', title: 'Histórico', component: Vacia },
        ]),
        { provide: TitleStrategy, useExisting: TituloDeLaPagina },
        { provide: CortesConocidos, useValue: { pedir, delCorte: () => conocido.corte } },
      ],
    });
    const harness = await RouterTestingHarness.create();
    const titulo = TestBed.inject(Title);

    await harness.navigateByUrl('/historico');
    TestBed.tick();
    expect(titulo.getTitle()).toBe('Histórico · Conciliación de tarjetas');

    await harness.navigateByUrl('/errores/7');
    TestBed.tick();
    expect(pedir).toHaveBeenCalledWith('7');
    expect(titulo.getTitle()).toBe('Errores · Conciliación de tarjetas');
    conocido.corte = CORTE;
    await harness.navigateByUrl('/errores/7?rastro=1');
    TestBed.tick();
    expect(titulo.getTitle()).toBe('Errores · Liquidador A · corte del 11 al 17-nov-2026 · Conciliación de tarjetas');
  });
});
