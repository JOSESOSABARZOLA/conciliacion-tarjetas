import { formatearFecha, formatearFechaHora, formatearImporte, formatearPeriodo } from './formatos';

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
});
