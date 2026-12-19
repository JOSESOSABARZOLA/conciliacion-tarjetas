import {
  fechasDeLosVales,
  formatearFecha,
  formatearFechaHora,
  formatearImporte,
  formatearPeriodo,
  formatearPorcentaje,
  formatearRangoDeFechas,
  importesLegibles,
  nombreDelCorte,
} from './formatos';

describe('Formatos de Ecuador (CUI-23)', () => {
  it('da formato al importe sin convertirlo a número: miles con punto, coma decimal y signo', () => {
    expect(formatearImporte('748917.92')).toBe('USD 748.917,92');
    expect(formatearImporte('1520.30')).toBe('USD 1.520,30');
    expect(formatearImporte('-15.30')).toBe('USD -15,30');
    expect(formatearImporte('0.00')).toBe('USD 0,00');
    expect(formatearImporte('5')).toBe('USD 5,00');
    expect(formatearImporte('123456789012.34')).toBe('USD 123.456.789.012,34');
    expect(formatearImporte(null)).toBe('—');
    expect(formatearImporte('no es un importe')).toBe('no es un importe');
  });

  it('CP-RNF075-13 da el formato del panel a los importes dentro de una frase del backend y deja lo demás igual (UXQ-07)', () => {
    expect(importesLegibles('AX tiene el mismo lote y vale por 197.23 (asiento 88). El vale es de 200.00.')).toBe(
      'AX tiene el mismo lote y vale por USD 197,23 (asiento 88). El vale es de USD 200,00.',
    );
    expect(importesLegibles('El vale es 5.00 mayor (liquidador − ERP: -5.00).')).toBe(
      'El vale es USD 5,00 mayor (liquidador − ERP: USD -5,00).',
    );
    expect(importesLegibles('Lo elegido suma 15230.50 y se debía pagar 15230.00: la diferencia es 0.50')).toBe(
      'Lo elegido suma USD 15.230,50 y se debía pagar USD 15.230,00: la diferencia es USD 0,50',
    );
    // Lo que no es un importe no cambia: enteros, porcentajes, versiones, fechas con puntos, ya con formato o pegado a letras
    const sinImportes = [
      'Hay 120 vales en el lote 4521 y el asiento 99',
      'Se cruzó el 26.32 % y el 4.50%',
      'Pack diners 0.24.0, fecha 11.11.2026',
      'Ya con formato: USD 1.520,30',
      'Código A12.50 y valor 3.5 o 12.345',
    ];
    for (const texto of sinImportes) {
      expect(importesLegibles(texto)).toBe(texto);
    }
    expect(importesLegibles(null)).toBeNull();
    expect(importesLegibles('')).toBe('');
  });

  it('muestra las fechas como dd-mmm-aaaa y las marcas de tiempo en la hora de Ecuador', () => {
    expect(formatearFecha('2026-11-17')).toBe('17-nov-2026');
    expect(formatearFecha('2026-01-05')).toBe('05-ene-2026');
    expect(formatearFecha('2026-12-02T01:38:04Z')).toBe('01-dic-2026');
    expect(formatearFechaHora('2026-12-02T01:38:04Z')).toBe('01-dic-2026 20:38');
    expect(formatearFechaHora('2026-12-01T10:05:00-05:00')).toBe('01-dic-2026 10:05');
    expect(formatearFecha(null)).toBe('—');
    expect(formatearPeriodo('2026-11-16 a 2026-11-30')).toBe('16-nov-2026 a 30-nov-2026');
    expect(formatearPeriodo('otro texto')).toBe('otro texto');
  });

  it('CP-RNF073-1 da formato al porcentaje con coma decimal sin convertirlo a número', () => {
    expect(formatearPorcentaje('26.32')).toBe('26,32 %');
    expect(formatearPorcentaje('100.00')).toBe('100,00 %');
    expect(formatearPorcentaje('0')).toBe('0 %');
    expect(formatearPorcentaje('-3.50')).toBe('-3,50 %');
    expect(formatearPorcentaje(null)).toBe('—');
    expect(formatearPorcentaje(' ')).toBe('—');
    expect(formatearPorcentaje('sin dato')).toBe('sin dato');
  });

  it('CP-RNF070-38 las fechas de un corte en corto: el mes y el año una sola vez si se repiten', () => {
    expect(formatearRangoDeFechas('2026-11-04', '2026-11-10')).toBe('04 al 10-nov-2026');
    expect(formatearRangoDeFechas('2026-11-28', '2026-12-04')).toBe('28-nov al 04-dic-2026');
    expect(formatearRangoDeFechas('2026-12-28', '2027-01-03')).toBe('28-dic-2026 al 03-ene-2027');
  });

  it('CP-RNF075-16 las fechas de un corte son las de sus vales, tal como constan; sin vales guardados no se inventa ninguna (AP-442, AP-444)', () => {
    expect(fechasDeLosVales({ valesDesde: '2026-11-12', valesHasta: '2026-11-26' })).toBe('12 al 26-nov-2026');
    expect(fechasDeLosVales({ valesDesde: '2026-11-28', valesHasta: '2026-12-02' })).toBe('28-nov al 02-dic-2026');
    expect(fechasDeLosVales({ valesDesde: '2026-11-26', valesHasta: '2026-11-26' })).toBe('26-nov-2026');
    expect(fechasDeLosVales({ valesDesde: null, valesHasta: null })).toBeNull();
    expect(nombreDelCorte({ valesDesde: '2026-11-12', valesHasta: '2026-11-26' })).toBe('Corte del 12 al 26-nov-2026');
    expect(nombreDelCorte({ valesDesde: null, valesHasta: null })).toBe('Corte por preparar');
  });
});
