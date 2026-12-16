import { enColaEnPalabras } from './cola';

describe('Corrida en cola en palabras (AP-391)', () => {
  it('CP-026-01-8 dice la posición y cuántas corren, tal como llegan del backend', () => {
    expect(enColaEnPalabras(2, 7)).toBe(
      'En cola: posición 2. Corren 7 corridas',
    );
  });

  it('CP-026-01-8 con una sola corriendo, en singular', () => {
    expect(enColaEnPalabras(1, 1)).toBe('En cola: posición 1. Corre 1 corrida');
  });

  it('CP-026-01-8 sin posición ni cuántas corren, solo que está en cola', () => {
    expect(enColaEnPalabras(null, null)).toBe('En cola');
  });
});
