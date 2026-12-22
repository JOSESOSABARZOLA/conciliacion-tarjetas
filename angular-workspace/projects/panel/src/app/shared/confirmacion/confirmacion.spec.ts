import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialog } from '@angular/material/dialog';
import { confirmar } from './confirmacion';

function boton(texto: string): HTMLButtonElement {
  return Array.from(document.querySelectorAll('conc-confirmacion button')).find(
    (b) => b.textContent?.trim() === texto,
  ) as HTMLButtonElement;
}

describe('Confirmacion (CUI-29)', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      providers: [{ provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } }],
    }).compileComponents();
  });

  it('CP-RNF070-206 sin campo de motivo (todo motivo va por justificar()): confirmar devuelve verdadero (F23, AP-476)', async () => {
    const respuesta = confirmar(TestBed.inject(MatDialog), {
      titulo: 'Reprocesar los errores',
      consecuencia: 'Se vuelven a cruzar los errores abiertos.',
      accion: 'Reprocesar',
    });
    await Promise.resolve();
    TestBed.tick();
    expect(document.querySelector('conc-confirmacion textarea')).toBeNull();

    boton('Reprocesar').click();
    expect(await respuesta).toBe(true);
  });

  it('muestra el resumen de lo que se confirma, con cada dato y su etiqueta', async () => {
    const respuesta = confirmar(TestBed.inject(MatDialog), {
      titulo: 'Rechazar el cruce propuesto',
      consecuencia: 'El vale vuelve a la bandeja de errores.',
      accion: 'Rechazar',
      resumen: [
        { etiqueta: 'Vale', valor: '450021' },
        { etiqueta: 'Regla', valor: 'vale-cxc-por-fecha' },
      ],
    });
    await Promise.resolve();
    TestBed.tick();
    const etiquetas = Array.from(document.querySelectorAll('conc-confirmacion dt')).map((dt) => dt.textContent?.trim());
    const valores = Array.from(document.querySelectorAll('conc-confirmacion dd')).map((dd) => dd.textContent?.trim());
    expect(etiquetas).toEqual(['Vale', 'Regla']);
    expect(valores).toEqual(['450021', 'vale-cxc-por-fecha']);
    boton('Cancelar').click();
    expect(await respuesta).toBe(false);
  });

  it('sin resumen, no hay lista de datos', async () => {
    const respuesta = confirmar(TestBed.inject(MatDialog), {
      titulo: 'Marcar entregado',
      consecuencia: 'El archivo queda entregado al ERP.',
      accion: 'Marcar entregado',
    });
    await Promise.resolve();
    TestBed.tick();
    expect(document.querySelector('conc-confirmacion dl')).toBeNull();
    boton('Cancelar').click();
    expect(await respuesta).toBe(false);
  });

  it('cancelar devuelve nulo', async () => {
    const respuesta = confirmar(TestBed.inject(MatDialog), {
      titulo: 'Marcar entregado',
      consecuencia: 'El archivo queda entregado al ERP.',
      accion: 'Marcar entregado',
    });
    await Promise.resolve();
    TestBed.tick();
    boton('Cancelar').click();
    expect(await respuesta).toBe(false);
  });
});
