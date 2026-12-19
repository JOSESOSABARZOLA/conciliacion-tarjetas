import { ANCHO_DE_DIALOGO, hasta, PUNTOS_DE_CORTE } from './medidas';

describe('Medidas del sistema de diseño (UXD-15)', () => {
  it('CP-RNF070-75 los puntos de corte son 720, 1024 y 1280 px, y «hasta» no solapa con «desde»', () => {
    expect(PUNTOS_DE_CORTE).toEqual({ medio: 720, amplio: 1024, escritorio: 1280 });
    expect(hasta(PUNTOS_DE_CORTE.medio)).toBe('(max-width: 719.98px)');
    expect(hasta(PUNTOS_DE_CORTE.escritorio)).toBe('(max-width: 1279.98px)');
  });

  it('CP-RNF070-75 los diálogos tienen tres anchos: pequeño, mediano y grande', () => {
    expect(ANCHO_DE_DIALOGO).toEqual({ pequeno: '32rem', mediano: '40rem', grande: '60rem' });
  });
});
