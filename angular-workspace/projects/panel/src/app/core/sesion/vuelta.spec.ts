import { vueltaSegura } from './vuelta';

describe('vueltaSegura (NAV-5)', () => {
  it('CP-RNF070-76 acepta un camino interno del panel, con sus filtros', () => {
    expect(vueltaSegura('/errores/7?rastro=3')).toBe('/errores/7?rastro=3');
    expect(vueltaSegura('/cortes/7/estado-cuenta')).toBe('/cortes/7/estado-cuenta');
  });

  it('CP-RNF070-76 rechaza lo que no es un camino interno: otro sitio, un esquema, barras invertidas o el acceso', () => {
    for (const valor of [
      null,
      undefined,
      '',
      'https://ejemplo.invalid/x',
      '//ejemplo.invalid/x',
      '/\\ejemplo.invalid',
      'javascript:alert(1)',
      '/javascript:alert(1)',
      'errores/7',
      '/acceso',
      '/acceso?returnUrl=/dashboard',
      '/errores/7\nSet-Cookie',
      '/' + 'a'.repeat(2001),
    ]) {
      expect(vueltaSegura(valor), String(valor)).toBeNull();
    }
  });
});
