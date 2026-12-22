import { TestBed } from '@angular/core/testing';
import { Densidad, DensidadDeTablas } from './densidad';

describe('Densidad (UXM-11)', () => {
  beforeEach(() => sessionStorage.clear());
  afterEach(() => sessionStorage.clear());

  it('CP-RNF070-235 el conmutador dice cuál está elegida, y la elección dura lo que la pestaña del navegador', async () => {
    const fixture = TestBed.createComponent(Densidad);
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;
    const botones = Array.from(elemento.querySelectorAll('button'));
    const pulsados = () => botones.map((boton) => boton.getAttribute('aria-pressed'));
    expect(elemento.querySelector('[role="group"]')?.getAttribute('aria-label')).toBe('Densidad de la tabla');
    expect(botones.map((boton) => boton.textContent?.trim())).toEqual(['Cómoda', 'Compacta']);
    expect(pulsados()).toEqual(['true', 'false']);

    botones[1].click();
    await fixture.whenStable();
    expect(pulsados()).toEqual(['false', 'true']);

    // Otra pantalla de la misma pestaña, o la misma al recargar, la encuentra elegida
    TestBed.resetTestingModule();
    expect(TestBed.inject(DensidadDeTablas).compacta()).toBe(true);
  });
});
