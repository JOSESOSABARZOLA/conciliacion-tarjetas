import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { CorteDetalle } from '../api/contrato';
import { contextoDelCorte, CortesConocidos, tituloConLiquidador } from './cortes-conocidos';

describe('CortesConocidos (iteración 2, plan 1.6)', () => {
  it('CP-RNF070-39 pide cada corte una sola vez y lo da con el nombre de su liquidador', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const cortes = TestBed.inject(CortesConocidos);
    const http = TestBed.inject(HttpTestingController);

    cortes.pedir('7');
    cortes.pedir('7');
    expect(cortes.delCorte(7)).toBeUndefined();
    http.expectOne('/api/v1/cortes/7').flush({ corteId: 7, bancoId: 2, fechaDesde: '2026-11-04', fechaHasta: '2026-11-10', valesDesde: '2026-11-05', valesHasta: '2026-11-09' });
    http.expectOne('/api/v1/bancos').flush([{ id: 2, nombre: 'Diners Club' }]);
    http.verify();

    expect(cortes.delCorte(7)).toEqual({ liquidador: 'Diners Club', valesDesde: '2026-11-05', valesHasta: '2026-11-09' });
    expect(cortes.delCorte(null)).toBeUndefined();
  });

  it('CP-RNF070-39 el título lleva el liquidador y el contexto el periodo; sin el corte, solo la pantalla', () => {
    const corte = { liquidador: 'Diners Club', valesDesde: '2026-11-05', valesHasta: '2026-11-09' };

    expect(tituloConLiquidador('Errores', corte)).toBe('Errores · Diners Club');
    expect(tituloConLiquidador('Errores', undefined)).toBe('Errores');
    expect(contextoDelCorte(corte, 'lo que el motor no pudo conciliar')).toBe(
      'Corte del 05 al 09-nov-2026 · lo que el motor no pudo conciliar',
    );
    expect(contextoDelCorte(undefined, 'lo que el motor no pudo conciliar')).toBe('Lo que el motor no pudo conciliar');
  });

  it('CP-RNF075-16 sin preparar, el contexto dice «Corte por preparar»; al recargarlo preparado, toma las fechas de sus vales (AP-444)', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const cortes = TestBed.inject(CortesConocidos);
    const http = TestBed.inject(HttpTestingController);
    const sinPreparar = { corteId: 7, bancoId: 2, fechaDesde: '2026-11-11', fechaHasta: '2026-12-01', valesDesde: null, valesHasta: null };
    cortes.pedir('7');
    http.expectOne('/api/v1/cortes/7').flush(sinPreparar);
    http.expectOne('/api/v1/bancos').flush([{ id: 2, nombre: 'Diners Club' }]);
    expect(contextoDelCorte(cortes.delCorte(7), 'lo que…')).toBe('Corte por preparar · lo que…');

    cortes.anotar({ ...sinPreparar, valesDesde: '2026-11-12', valesHasta: '2026-11-26' } as CorteDetalle);
    expect(cortes.delCorte(7)).toEqual({ liquidador: 'Diners Club', valesDesde: '2026-11-12', valesHasta: '2026-11-26' });
    expect(contextoDelCorte(cortes.delCorte(7), 'lo que…')).toBe('Corte del 12 al 26-nov-2026 · lo que…');
    // Un corte que el marco no conoce no se anota: se pide con su liquidador
    cortes.anotar({ ...sinPreparar, corteId: 9 } as CorteDetalle);
    expect(cortes.delCorte(9)).toBeUndefined();
  });
});
