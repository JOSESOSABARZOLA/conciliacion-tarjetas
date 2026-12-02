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

  it('pide el motivo cuando la acción lo exige y devuelve lo escrito', async () => {
    const respuesta = confirmar(TestBed.inject(MatDialog), {
      titulo: 'Reprocesar los errores',
      consecuencia: 'Se vuelven a cruzar los errores abiertos.',
      accion: 'Reprocesar',
      motivo: 'Motivo',
    });
    await Promise.resolve();
    TestBed.tick();
    expect(document.querySelector('conc-confirmacion')?.textContent).toContain('Motivo (obligatorio)');

    boton('Reprocesar').click();
    TestBed.tick();
    expect(document.querySelector('conc-confirmacion mat-error')?.textContent).toContain('Escriba el motivo.');

    const motivo = document.querySelector('conc-confirmacion textarea') as HTMLTextAreaElement;
    motivo.value = ' Llegó el registro de caja ';
    motivo.dispatchEvent(new Event('input'));
    boton('Reprocesar').click();
    expect(await respuesta).toEqual({ motivo: 'Llegó el registro de caja' });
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
    expect(await respuesta).toBeNull();
  });
});
