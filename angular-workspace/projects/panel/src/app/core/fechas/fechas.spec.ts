import { TestBed } from '@angular/core/testing';
import { DateAdapter, MAT_DATE_FORMATS, MatDateFormats } from '@angular/material/core';
import { aFechaDeLaApi, deFechaDeLaApi, proveerFechas } from './fechas';

function adaptador(): { fechas: DateAdapter<Date>; formatos: MatDateFormats } {
  TestBed.configureTestingModule({ providers: proveerFechas() });
  return { fechas: TestBed.inject(DateAdapter<Date>), formatos: TestBed.inject(MAT_DATE_FORMATS) };
}

describe('Fechas de los campos (iteración 2, plan 1.4)', () => {
  it('CP-RNF070-37 lee dd/mm/aaaa como día, mes y año, y no como la fecha de EE. UU.', () => {
    const { fechas, formatos } = adaptador();
    const leida = fechas.parse('09/12/2026', formatos.parse.dateInput) as Date;

    expect([leida.getFullYear(), leida.getMonth(), leida.getDate()]).toEqual([2026, 11, 9]);
    expect(fechas.parse(' 1/2/2027 ', formatos.parse.dateInput)?.getMonth()).toBe(1);
    expect(fechas.parse('', formatos.parse.dateInput)).toBeNull();
  });

  it('CP-RNF070-37 rechaza los días que no existen y el texto que no es una fecha', () => {
    const { fechas, formatos } = adaptador();
    const invalida = (texto: string): boolean => !fechas.isValid(fechas.parse(texto, formatos.parse.dateInput) as Date);

    expect(invalida('31/02/2026')).toBe(true);
    expect(invalida('29/02/2027')).toBe(true);
    expect(invalida('29/02/2028')).toBe(false);
    expect(invalida('2026-12-09')).toBe(true);
    expect(invalida('mañana')).toBe(true);
  });

  it('CP-RNF070-37 escribe la fecha del campo como dd/mm/aaaa', () => {
    const { fechas, formatos } = adaptador();

    expect(fechas.format(new Date(2026, 0, 5), formatos.display.dateInput)).toBe('05/01/2026');
  });

  it('CP-RNF070-37 hacia la API la fecha va como AAAA-MM-DD, y de vuelta al campo', () => {
    expect(aFechaDeLaApi(new Date(2026, 11, 9))).toBe('2026-12-09');
    expect(aFechaDeLaApi(null)).toBe('');
    expect(deFechaDeLaApi('2026-12-09')?.getDate()).toBe(9);
    expect(deFechaDeLaApi('')).toBeNull();
    expect(deFechaDeLaApi('09/12/2026')).toBeNull();
  });
});
