import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Encabezado } from './encabezado';

@Component({
  imports: [Encabezado],
  template: `
    <conc-encabezado titulo="Errores del corte" sobretitulo="Liquidador A" contexto="5 pendientes · 0 resueltos">
      <span conc-estados class="etiqueta">Con pendientes</span>
      <button conc-acciones type="button">Reprocesar</button>
    </conc-encabezado>
  `,
})
class Anfitrion {}

describe('Encabezado (rediseño, plan §6)', () => {
  it('lleva un solo h1 con su sobretítulo y su contexto, las etiquetas junto al título y las acciones aparte', async () => {
    const fixture = TestBed.createComponent(Anfitrion);
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;

    expect(elemento.querySelectorAll('h1')).toHaveLength(1);
    expect(elemento.querySelector('h1')?.textContent?.trim()).toBe('Errores del corte');
    expect(elemento.querySelector('.sobretitulo')?.textContent).toBe('Liquidador A');
    expect(elemento.querySelector('.contexto')?.textContent).toBe('5 pendientes · 0 resueltos');
    expect(elemento.querySelector('.estados .etiqueta')?.textContent).toBe('Con pendientes');
    expect(elemento.querySelector('.acciones-de-pantalla button')?.textContent).toBe('Reprocesar');
  });
});
