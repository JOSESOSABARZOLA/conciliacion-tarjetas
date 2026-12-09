import { Clipboard } from '@angular/cdk/clipboard';
import { TestBed } from '@angular/core/testing';
import { Avisos } from '../../core/avisos/avisos';
import { Copiable } from './copiable';

describe('Copiable (iteración 2, plan 1.14)', () => {
  it('CP-RNF070-47 se ve el principio, el valor entero queda en el título y para el lector, y el botón lo copia entero', () => {
    const copiados: string[] = [];
    const avisos: string[] = [];
    TestBed.configureTestingModule({
      providers: [
        { provide: Clipboard, useValue: { copy: (texto: string) => copiados.push(texto) > 0 } },
        { provide: Avisos, useValue: { exito: (texto: string) => avisos.push(texto) } },
      ],
    });
    const fixture = TestBed.createComponent(Copiable);
    fixture.componentRef.setInput('valor', 'a1b2c3d4e5f60718293a4b5c6d7e8f90');
    fixture.componentRef.setInput('nombre', 'la huella completa');
    fixture.detectChanges();
    const elemento = fixture.nativeElement as HTMLElement;

    expect(elemento.querySelector('[aria-hidden="true"]')?.textContent).toBe('a1b2c3d4e5f6…');
    expect(elemento.querySelector('.valor')?.getAttribute('title')).toBe('a1b2c3d4e5f60718293a4b5c6d7e8f90');
    expect(elemento.querySelector('.solo-lector')?.textContent).toBe('a1b2c3d4e5f60718293a4b5c6d7e8f90');
    const boton = elemento.querySelector('button') as HTMLButtonElement;
    expect(boton.getAttribute('aria-label')).toBe('Copiar la huella completa');
    boton.click();
    expect(copiados).toEqual(['a1b2c3d4e5f60718293a4b5c6d7e8f90']);
    expect(avisos).toEqual(['Copiado al portapapeles']);

    fixture.componentRef.setInput('largo', 7);
    fixture.componentRef.setInput('valor', '1a2b3c4d5e6f');
    fixture.detectChanges();
    expect(elemento.querySelector('[aria-hidden="true"]')?.textContent).toBe('1a2b3c4…');
  });
});
