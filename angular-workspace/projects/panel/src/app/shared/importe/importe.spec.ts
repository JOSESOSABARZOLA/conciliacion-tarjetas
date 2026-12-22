import { TestBed } from '@angular/core/testing';
import { Importe, ModoDeImporte } from './importe';

function importe(valor: string | null, modo: ModoDeImporte = 'importe', moneda = true) {
  const fixture = TestBed.createComponent(Importe);
  fixture.componentRef.setInput('valor', valor);
  fixture.componentRef.setInput('modo', modo);
  fixture.componentRef.setInput('moneda', moneda);
  fixture.detectChanges();
  const elemento = fixture.nativeElement as HTMLElement;
  return { elemento, texto: elemento.textContent?.replace(/\s+/g, ' ').trim(), icono: elemento.querySelector('conc-icono') };
}

describe('conc-importe (UXC-33; N-02, AP-472)', () => {
  it('CP-RNF070-191 da formato a lo que manda el servidor, con o sin la moneda, y no inventa un valor', () => {
    expect(importe('1041.06').texto).toBe('USD 1.041,06');
    expect(importe('1041.06', 'importe', false).texto).toBe('1.041,06');
    expect(importe(null).texto).toBe('—');
    const total = importe('295.4', 'total');
    expect(total.texto).toBe('USD 295,40');
    expect(total.elemento.classList).toContain('importe--total');
  });

  it('CP-RNF070-192 la diferencia lleva signo, icono y palabra; en Peligro si no cuadra y el cero, sin color', () => {
    const menos = importe('-45.10', 'diferencia', false);
    expect(menos.texto).toBe('−45,10 de menos');
    // El icono del menos: un círculo con la raya, sin la vertical del más
    expect(menos.icono?.querySelector('path')?.getAttribute('d')).toBe('M8 12h8');
    expect(menos.icono?.getAttribute('aria-hidden')).toBe('true');
    expect(menos.elemento.classList).toContain('importe--no-cuadra');

    TestBed.resetTestingModule();
    const mas = importe('4.5', 'diferencia', false);
    expect(mas.texto).toBe('+4,50 de más');
    expect(mas.elemento.classList).toContain('importe--no-cuadra');
    expect(mas.icono?.querySelector('path')?.getAttribute('d')).toBe('M12 8v8M8 12h8');

    TestBed.resetTestingModule();
    const cero = importe('0.00', 'diferencia', false);
    expect(cero.texto).toBe('0,00');
    expect(cero.icono).toBeNull();
    expect(cero.elemento.classList).toContain('importe--cero');
    expect(cero.elemento.classList).not.toContain('importe--no-cuadra');

    TestBed.resetTestingModule();
    expect(importe(null, 'diferencia', false).elemento.className).toBe('');
  });
});
