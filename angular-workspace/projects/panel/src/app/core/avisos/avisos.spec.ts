import { TestBed } from '@angular/core/testing';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Avisos } from './avisos';

function conAncho(estrecha: boolean) {
  vi.stubGlobal('matchMedia', (consulta: string) => ({ matches: estrecha && consulta.includes('max-width: 719.98px') }));
  const open = vi.fn();
  TestBed.configureTestingModule({ providers: [{ provide: MatSnackBar, useValue: { open } }] });
  return { avisos: TestBed.inject(Avisos), open };
}

describe('Avisos (CUI-31; F3-2, AP-474)', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('CP-RNF070-195 abajo a la derecha; por debajo de 720 px, abajo al centro; 6 s, polite y con «Cerrar»', () => {
    const ancha = conAncho(false);
    ancha.avisos.exito('Se rechazó el cruce.');
    expect(ancha.open).toHaveBeenCalledWith('Se rechazó el cruce.', 'Cerrar', {
      duration: 6000,
      politeness: 'polite',
      horizontalPosition: 'end',
      verticalPosition: 'bottom',
    });

    TestBed.resetTestingModule();
    const estrecha = conAncho(true);
    estrecha.avisos.exito('Se rechazó el cruce.');
    expect(estrecha.open.mock.calls[0][2].horizontalPosition).toBe('center');
  });
});
