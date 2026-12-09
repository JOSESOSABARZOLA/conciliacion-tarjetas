import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { contextoDelCorte, CortesConocidos, tituloConLiquidador } from './cortes-conocidos';

describe('CortesConocidos (iteración 2, plan 1.6)', () => {
  it('CP-RNF070-39 pide cada corte una sola vez y lo da con el nombre de su liquidador', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const cortes = TestBed.inject(CortesConocidos);
    const http = TestBed.inject(HttpTestingController);

    cortes.pedir('7');
    cortes.pedir('7');
    expect(cortes.delCorte(7)).toBeUndefined();
    http.expectOne('/api/v1/cortes/7').flush({ corteId: 7, bancoId: 2, fechaDesde: '2026-11-04', fechaHasta: '2026-11-10' });
    http.expectOne('/api/v1/bancos').flush([{ id: 2, nombre: 'Diners Club' }]);
    http.verify();

    expect(cortes.delCorte(7)).toEqual({ liquidador: 'Diners Club', fechaDesde: '2026-11-04', fechaHasta: '2026-11-10' });
    expect(cortes.delCorte(null)).toBeUndefined();
  });

  it('CP-RNF070-39 el título lleva el liquidador y el contexto el periodo; sin el corte, solo la pantalla', () => {
    const corte = { liquidador: 'Diners Club', fechaDesde: '2026-11-04', fechaHasta: '2026-11-10' };

    expect(tituloConLiquidador('Errores', corte)).toBe('Errores · Diners Club');
    expect(tituloConLiquidador('Errores', undefined)).toBe('Errores');
    expect(contextoDelCorte(corte, 'lo que el motor no pudo conciliar')).toBe(
      'Corte del 04 al 10-nov-2026 · lo que el motor no pudo conciliar',
    );
    expect(contextoDelCorte(undefined, 'lo que el motor no pudo conciliar')).toBe('Lo que el motor no pudo conciliar');
  });
});
