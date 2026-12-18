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

  it('CP-RNF070-99 toma la forma de lo que carga: una tabla, tarjetas o un detalle (UXC-14)', async () => {
    const fixture = TestBed.createComponent(Cargando);
    fixture.componentRef.setInput('forma', 'tabla');
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;
    expect(elemento.querySelector('.cabecera')).not.toBeNull();
    expect(elemento.querySelectorAll('.fila').length).toBe(5);

    fixture.componentRef.setInput('forma', 'tarjetas');
    await fixture.whenStable();
    expect(elemento.querySelectorAll('.rejilla .tarjeta').length).toBe(3);

    fixture.componentRef.setInput('forma', 'detalle');
    await fixture.whenStable();
    expect(elemento.querySelectorAll('.par').length).toBe(3);
    expect(elemento.querySelector('[role="status"] .solo-lector')?.textContent).toBe('Cargando…');
  });
});

