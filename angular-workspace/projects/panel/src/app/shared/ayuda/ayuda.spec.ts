import { FocusMonitor } from '@angular/cdk/a11y';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { Ayuda } from './ayuda';

async function abrir() {
  TestBed.configureTestingModule({ providers: [{ provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } }] });
  const fixture = TestBed.createComponent(Ayuda);
  fixture.componentRef.setInput('termino', 'la diferencia');
  fixture.componentRef.setInput('texto', 'Lo acreditado menos el valor a pagar');
  await fixture.whenStable();
  const boton = (fixture.nativeElement as HTMLElement).querySelector('button') as HTMLButtonElement;
  const esperar = async () => {
    await new Promise((listo) => setTimeout(listo, 0));
    await fixture.whenStable();
  };
  return { boton, esperar };
}

const visible = () => document.querySelector('mat-tooltip-component')?.textContent?.trim() ?? null;

describe('Ayuda (N05)', () => {
  it('CP-RNF070-255 el botón se llama «Qué es…», describe el término y no usa el title del navegador', async () => {
    const { boton } = await abrir();
    expect(boton.getAttribute('aria-label')).toBe('Qué es la diferencia');
    expect(boton.type).toBe('button');
    expect(boton.hasAttribute('title')).toBe(false);
    const descripcion = document.getElementById(boton.getAttribute('aria-describedby') ?? '');
    expect(descripcion?.textContent).toBe('Lo acreditado menos el valor a pagar');
    expect(visible()).toBeNull();
  });

  it('CP-RNF070-255 se abre al tocar y con el foco del teclado, y Esc lo cierra', async () => {
    const { boton, esperar } = await abrir();
    const cerrarConEsc = async () => {
      document.body.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', keyCode: 27, bubbles: true }));
      await esperar();
    };

    boton.click();
    await esperar();
    expect(visible()).toBe('Lo acreditado menos el valor a pagar');
    await cerrarConEsc();
    expect(visible()).toBeNull();

    TestBed.inject(FocusMonitor).focusVia(boton, 'keyboard');
    await esperar();
    expect(visible()).toBe('Lo acreditado menos el valor a pagar');
    await cerrarConEsc();
    expect(visible()).toBeNull();
  });
});
