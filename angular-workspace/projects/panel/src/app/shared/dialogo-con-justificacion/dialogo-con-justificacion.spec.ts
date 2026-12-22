import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { EMPTY, Subject } from 'rxjs';
import { DatosDeJustificacion, DialogoConJustificacion } from './dialogo-con-justificacion';

async function abrir(datos: DatosDeJustificacion) {
  const cerrar = vi.fn();
  const teclas = new Subject<KeyboardEvent>();
  const referencia = { id: 'conc-dialogo-prueba', close: cerrar, keydownEvents: () => teclas, backdropClick: () => EMPTY };
  TestBed.configureTestingModule({
    providers: [
      { provide: MAT_DIALOG_DATA, useValue: datos },
      { provide: MatDialogRef, useValue: referencia },
    ],
  });
  const fixture = TestBed.createComponent(DialogoConJustificacion);
  await fixture.whenStable();
  const elemento = fixture.nativeElement as HTMLElement;
  const escribir = async (texto: string) => {
    const campo = elemento.querySelector('textarea') as HTMLTextAreaElement;
    campo.value = texto;
    campo.dispatchEvent(new Event('input'));
    await fixture.whenStable();
  };
  const enviar = async () => {
    elemento.querySelector('form')?.dispatchEvent(new Event('submit', { cancelable: true }));
    await fixture.whenStable();
  };
  return { fixture, elemento, cerrar, teclas, escribir, enviar };
}

const RECHAZAR: DatosDeJustificacion = {
  titulo: 'Rechazar el cruce',
  consecuencia: 'La liquidación vuelve a quedar sin acreditación.',
  objeto: ['Liquidación 12345 · USD 1.520,30'],
  accion: 'Rechazar',
  destructiva: true,
};

describe('DialogoConJustificacion (UXC-10; UXR-10)', () => {
  it('CP-RNF070-92 dice qué se hace, sobre qué y con qué consecuencia; el motivo es obligatorio', async () => {
    const { elemento, cerrar, enviar } = await abrir(RECHAZAR);

    expect(elemento.querySelector('h2')?.textContent).toBe('Rechazar el cruce');
    expect(elemento.querySelector('.objeto li')?.textContent).toBe('Liquidación 12345 · USD 1.520,30');
    expect(elemento.querySelector('mat-label')?.textContent).toBe('Motivo (obligatorio)');
    const accion = elemento.querySelector('button[type="submit"]') as HTMLButtonElement;
    expect(accion.classList).toContain('boton-peligro');
    await enviar();
    expect(cerrar).not.toHaveBeenCalled();
    expect(elemento.querySelector('mat-error')?.textContent).toContain('Escriba el motivo');
  });

  it('CP-RNF070-92 sin acción propia, devuelve el motivo sin espacios a los lados', async () => {
    const { cerrar, escribir, enviar } = await abrir(RECHAZAR);
    await escribir('  El banco acreditó otra liquidación  ');
    await enviar();
    expect(cerrar).toHaveBeenCalledWith('El banco acreditó otra liquidación');
  });

  it('CP-RNF070-92 con la acción de la pantalla: «Guardando…», sin cerrar con Escape, y si falla lo explica sin perder el motivo', async () => {
    let fallar!: (error: unknown) => void;
    const guardar = vi.fn(() => new Promise<void>((_, rechazar) => (fallar = rechazar)));
    const { fixture, elemento, cerrar, teclas, escribir, enviar } = await abrir({ ...RECHAZAR, guardar });
    await escribir('Otra liquidación');
    await enviar();

    const accion = elemento.querySelector('button[type="submit"]') as HTMLButtonElement;
    expect(guardar).toHaveBeenCalledWith('Otra liquidación');
    expect(accion.textContent?.trim()).toBe('Guardando…');
    expect(accion.getAttribute('aria-disabled')).toBe('true');
    teclas.next(new KeyboardEvent('keydown', { key: 'Escape' }));
    expect(cerrar).not.toHaveBeenCalled();

    fallar({ quePaso: 'El cruce ya cambió.', porQue: null, queHacer: 'Vuelva a cargar la pantalla.', detalles: [] });
    await new Promise((listo) => setTimeout(listo, 0));
    await fixture.whenStable();
    expect(cerrar).not.toHaveBeenCalled();
    expect(elemento.querySelector('conc-diagnostico')?.textContent).toContain('El cruce ya cambió.');
    expect((elemento.querySelector('textarea') as HTMLTextAreaElement).value).toBe('Otra liquidación');
  });

  it('CP-RNF070-129 si la acción pide una casilla, no se hace sin marcarla, y explica por qué', async () => {
    const { elemento, cerrar, escribir, enviar } = await abrir({
      ...RECHAZAR,
      casilla: { texto: 'Confirmo que el ERP no importó este archivo', siFalta: 'Confirme que el ERP no lo importó.' },
    });
    await escribir('Archivo duplicado');
    await enviar();
    expect(cerrar).not.toHaveBeenCalled();
    expect(elemento.querySelector('[role="alert"]')?.textContent).toContain('Confirme que el ERP no lo importó.');

    (elemento.querySelector('mat-checkbox input') as HTMLInputElement).click();
    await enviar();
    expect(cerrar).toHaveBeenCalledWith('Archivo duplicado');
  });

  it('CP-RNF070-208 lo que no se puede deshacer va en una alerta antes del campo; el sobretítulo dice sobre qué (F8 y F9, AP-476)', async () => {
    const { elemento } = await abrir({ ...RECHAZAR, objeto: undefined, sobretitulo: 'entrega.zip · Liquidación', irreversible: true });

    expect(elemento.querySelector('.sobretitulo')?.textContent?.trim()).toBe('entrega.zip · Liquidación');
    const alerta = elemento.querySelector('conc-alerta') as HTMLElement;
    expect(alerta.querySelector('.titulo')?.textContent?.trim()).toBe('No se puede deshacer');
    expect(alerta.textContent).toContain('La liquidación vuelve a quedar sin acreditación.');
    expect(alerta.compareDocumentPosition(elemento.querySelector('mat-form-field') as Node) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });

  it('CP-RNF070-208 sin «irreversible», la consecuencia es un párrafo y no hay alerta', async () => {
    const { elemento } = await abrir(RECHAZAR);
    expect(elemento.querySelector('conc-alerta')).toBeNull();
    expect(elemento.querySelector('.sobretitulo')).toBeNull();
  });
});

