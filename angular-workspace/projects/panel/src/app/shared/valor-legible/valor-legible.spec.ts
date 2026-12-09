import { TestBed } from '@angular/core/testing';
import { ValorLegible } from './valor-legible';

function pintar(valor: unknown): HTMLElement {
  const fixture = TestBed.createComponent(ValorLegible);
  fixture.componentRef.setInput('valor', valor);
  fixture.detectChanges();
  return fixture.nativeElement as HTMLElement;
}

describe('ValorLegible (iteración 2, plan 1.14)', () => {
  it('CP-RNF070-49 muestra un valor de configuración en listas, sin JSON', () => {
    expect(pintar('0.00').textContent?.trim()).toBe('0.00');
    expect(pintar(true).textContent?.trim()).toBe('Sí');
    expect(pintar(null).textContent?.trim()).toBe('—');
    expect(pintar([]).textContent?.trim()).toBe('—');

    const lista = pintar(['VISA', 'MASTERCARD']);
    expect(Array.from(lista.querySelectorAll(':scope > ul > li')).map((li) => li.textContent?.trim())).toEqual([
      'VISA',
      'MASTERCARD',
    ]);

    const objeto = pintar({ tolerancia: 0, marcas: ['VISA'], avanzado: { activo: false } });
    expect(Array.from(objeto.querySelectorAll(':scope > dl > div > dt')).map((dt) => dt.textContent)).toEqual([
      'tolerancia',
      'marcas',
      'avanzado',
    ]);
    expect(objeto.querySelector('ul li')?.textContent?.trim()).toBe('VISA');
    expect(objeto.querySelector('dl dl dd')?.textContent?.trim()).toBe('No');
    expect(objeto.textContent).not.toMatch(/[{}"[\]]/);
  });
});
