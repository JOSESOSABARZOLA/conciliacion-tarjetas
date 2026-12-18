import { TestBed } from '@angular/core/testing';
import { Comparador } from './comparador';

describe('Comparador (UXC-26; CUI-13)', () => {
  it('CP-RNF070-93 compara los dos lados fila por fila, con lo que no coincide primero y el resultado en texto', async () => {
    const fixture = TestBed.createComponent(Comparador);
    fixture.componentRef.setInput('ladoA', 'Vale (liquidador)');
    fixture.componentRef.setInput('ladoB', 'Cuenta por cobrar (ERP)');
    fixture.componentRef.setInput('filas', [
      { dato: 'Valor', a: 'USD 1.520,30', b: 'USD 1.520,30', coincide: true },
      { dato: 'Fecha', a: '17-nov-2026', b: '18-nov-2026', coincide: false },
      { dato: 'Autorización', a: '123456', b: '123456', coincide: true, llave: true },
      { dato: 'Marca', a: 'DINERS', b: null, coincide: null },
    ]);
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;
    const filas = Array.from(elemento.querySelectorAll('tbody tr'));

    expect(Array.from(elemento.querySelectorAll('thead th')).map((th) => th.textContent)).toEqual([
      'Dato',
      'Vale (liquidador)',
      'Cuenta por cobrar (ERP)',
      'Resultado',
    ]);
    expect(filas.map((fila) => fila.querySelector('th')?.textContent?.trim())).toEqual(['Fecha', 'Valor', 'Autorización llave', 'Marca']);
    expect(filas[0].classList).toContain('no-coincide');
    expect(filas[0].querySelector('.resultado')?.textContent?.trim()).toBe('No coincide');
    expect(filas[1].querySelector('.resultado')?.textContent?.trim()).toBe('Coincide');
    expect(filas[3].querySelectorAll('td')[1].textContent).toBe('—');
    expect(elemento.querySelector('caption')?.classList).toContain('solo-lector');
  });
});
