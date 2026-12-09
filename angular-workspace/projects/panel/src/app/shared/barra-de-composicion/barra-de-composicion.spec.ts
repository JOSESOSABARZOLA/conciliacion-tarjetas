import { TestBed } from '@angular/core/testing';
import { BarraDeComposicion } from './barra-de-composicion';

describe('BarraDeComposicion (rediseño, plan §6)', () => {
  it('CP-RNF075-1 la leyenda y el total son las cifras del backend; la barra solo dibuja los términos con vales', async () => {
    const fixture = TestBed.createComponent(BarraDeComposicion);
    fixture.componentRef.setInput('titulo', 'Composición del corte');
    fixture.componentRef.setInput('segmentos', [
      { texto: 'Conciliadas', conteo: 5, monto: '668.47', tono: 'exito' },
      { texto: 'Esperando al banco', conteo: 7, monto: '2375.00', tono: 'informacion' },
      { texto: 'Sobrantes', conteo: 0, monto: '0.00', tono: 'neutro' },
    ]);
    // El total es el del backend aunque no sea la suma de los segmentos que se pasan: el panel no suma.
    fixture.componentRef.setInput('total', { conteo: 19, monto: '4910.44' });
    fixture.componentRef.setInput('textoDelTotal', 'Total declarado');
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;

    const filas = Array.from(elemento.querySelectorAll('tbody tr')).map((fila) =>
      Array.from(fila.children).map((celda) => celda.textContent?.trim()),
    );
    expect(filas).toEqual([
      ['Conciliadas', '5', 'USD 668,47'],
      ['Esperando al banco', '7', 'USD 2.375,00'],
      ['Sobrantes', '0', 'USD 0,00'],
    ]);
    const total = Array.from(elemento.querySelectorAll('tfoot tr > *')).map((celda) => celda.textContent?.trim());
    expect(total).toEqual(['Total declarado', '19', 'USD 4.910,44']);

    const segmentos = Array.from(elemento.querySelectorAll<HTMLElement>('.barra .segmento'));
    expect(segmentos.map((segmento) => segmento.style.flexGrow)).toEqual(['5', '7']);
    expect(elemento.querySelector('.barra')?.getAttribute('aria-hidden')).toBe('true');
    expect(elemento.querySelector('caption')?.textContent).toBe('Composición del corte');
  });
});
