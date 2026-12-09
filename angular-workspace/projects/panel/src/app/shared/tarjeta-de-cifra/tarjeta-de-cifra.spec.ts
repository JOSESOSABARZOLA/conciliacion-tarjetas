import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { TarjetaDeCifra } from './tarjeta-de-cifra';

async function tarjeta(entradas: Record<string, unknown>): Promise<HTMLElement> {
  TestBed.configureTestingModule({ providers: [provideRouter([])] });
  const fixture = TestBed.createComponent(TarjetaDeCifra);
  for (const [nombre, valor] of Object.entries(entradas)) {
    fixture.componentRef.setInput(nombre, valor);
  }
  await fixture.whenStable();
  return fixture.nativeElement as HTMLElement;
}

describe('TarjetaDeCifra (rediseño, plan §6)', () => {
  it('muestra la cifra tal como llega, con su detalle y su enlace', async () => {
    const elemento = await tarjeta({
      etiqueta: 'Vales del corte',
      cifra: '19',
      detalle: 'USD 4.910,44 declarados',
      enlace: { texto: 'Revisar', ruta: '/errores/7' },
    });
    expect(elemento.querySelector('.etiqueta')?.textContent).toBe('Vales del corte');
    expect(elemento.querySelector('.valor')?.textContent).toBe('19');
    expect(elemento.querySelector('.detalle')?.textContent).toBe('USD 4.910,44 declarados');
    expect(elemento.querySelector('a')?.getAttribute('href')).toBe('/errores/7');
    expect(elemento.querySelector('.motivo')).toBeNull();
  });

  it('CP-RNF070-1 la que pide acción lleva el borde de color y además el motivo con icono y texto', async () => {
    const elemento = await tarjeta({ etiqueta: 'Errores abiertos', cifra: '4', pideAccion: 'peligro', motivo: 'Por resolver' });
    expect(elemento.querySelector('article')?.classList).toContain('cifra--peligro');
    expect(elemento.querySelector('.motivo conc-icono')).not.toBeNull();
    expect(elemento.querySelector('.motivo')?.textContent?.trim()).toBe('Por resolver');
  });
});
