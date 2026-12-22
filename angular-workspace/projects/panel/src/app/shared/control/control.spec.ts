import { TestBed } from '@angular/core/testing';
import { Control } from './control';

describe('Control (UXC-25; CUI-07)', () => {
  it('CP-RNF070-94 muestra las cifras del servidor y el veredicto en texto e icono, también cuando cuadra', async () => {
    const fixture = TestBed.createComponent(Control);
    fixture.componentRef.setInput('titulo', 'Control del corte');
    fixture.componentRef.setInput('cifras', [
      { etiqueta: 'Valor a pagar de las liquidaciones', valor: 'USD 3.840,25', detalle: 'Lo que debe llegar al banco' },
      { etiqueta: 'Diferencia', valor: 'USD 0,00' },
    ]);
    fixture.componentRef.setInput('cuadra', true);
    fixture.componentRef.setInput('veredicto', 'Cuadra');
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;

    expect(elemento.querySelector('section')?.getAttribute('aria-label')).toBe('Control del corte');
    const veredicto = elemento.querySelector('.veredicto') as HTMLElement;
    expect(veredicto.textContent?.trim()).toBe('Cuadra');
    expect(veredicto.classList).toContain('cuadra');
    expect(Array.from(elemento.querySelectorAll('dt')).map((dt) => dt.textContent)).toEqual([
      'Valor a pagar de las liquidaciones',
      'Diferencia',
    ]);
    expect(elemento.querySelector('.valor')?.textContent).toBe('USD 3.840,25');

    fixture.componentRef.setInput('cuadra', false);
    fixture.componentRef.setInput('veredicto', 'No cuadra: lo acreditado no es igual al valor a pagar');
    await fixture.whenStable();
    expect(veredicto.classList).toContain('no-cuadra');
    expect(veredicto.textContent?.trim()).toBe('No cuadra: lo acreditado no es igual al valor a pagar');
  });

  it('CP-RNF070-156 incrustado en una sección, no lleva marco propio: sin tarjetas anidadas (F5, AP-454)', async () => {
    const fixture = TestBed.createComponent(Control);
    fixture.componentRef.setInput('titulo', 'Ecuación de control');
    fixture.componentRef.setInput('cifras', []);
    fixture.componentRef.setInput('cuadra', true);
    fixture.componentRef.setInput('veredicto', 'Cuadra al centavo');
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;
    expect(elemento.classList).not.toContain('incrustado');

    fixture.componentRef.setInput('incrustado', true);
    await fixture.whenStable();
    expect(elemento.classList).toContain('incrustado');
  });
});
