import { TestBed } from '@angular/core/testing';
import { Cargando } from './cargando';

describe('Cargando (CUI-32; UXA-24)', () => {
  it('CP-RNF070-70 anuncia «Cargando» una vez, como región de estado ocupada, sin texto visible', async () => {
    const fixture = TestBed.createComponent(Cargando);
    await fixture.whenStable();
    const estado = (fixture.nativeElement as HTMLElement).querySelector('[role="status"]');

    expect(estado?.getAttribute('aria-live')).toBe('polite');
    expect(estado?.getAttribute('aria-busy')).toBe('true');
    expect(estado?.querySelector('.solo-lector')?.textContent).toBe('Cargando…');
    expect(estado?.querySelectorAll('.linea').length).toBe(3);
  });

  it('CP-RNF070-70 dibuja las líneas pedidas, con anchos alternos, y dice lo que carga', async () => {
    const fixture = TestBed.createComponent(Cargando);
    fixture.componentRef.setInput('lineas', 5);
    fixture.componentRef.setInput('texto', 'Cargando los sobrantes…');
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;
    const anchos = Array.from(elemento.querySelectorAll<HTMLElement>('.linea')).map((linea) => linea.style.width);

    expect(anchos).toEqual(['100%', '85%', '92%', '70%', '100%']);
    expect(elemento.querySelector('.solo-lector')?.textContent).toBe('Cargando los sobrantes…');
  });
});
