import { TestBed } from '@angular/core/testing';
import { TarjetasDeGrupo } from './tarjetas-de-grupo';

describe('TarjetasDeGrupo (UXC-27)', () => {
  it('CP-RNF070-95 cada grupo es un botón de filtro con sus cifras; la elegida lo dice y al pulsarla otra vez se quita', async () => {
    const fixture = TestBed.createComponent(TarjetasDeGrupo);
    fixture.componentRef.setInput('etiqueta', 'Errores pendientes por motivo');
    fixture.componentRef.setInput('grupos', [
      { valor: 'SIN_REGISTRO', etiqueta: 'Sin registro en el ERP', cantidad: 1204, monto: 'USD 15.230,00', sugerencia: 'Derivar a sobrante', pideAccion: true },
      { valor: 'VALOR', etiqueta: 'Diferencia de valor', cantidad: 3, monto: 'USD 12,40' },
    ]);
    fixture.componentRef.setInput('elegido', 'VALOR');
    const elegidos: (string | null)[] = [];
    fixture.componentInstance.elegir.subscribe((valor) => elegidos.push(valor));
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;
    const [primera, segunda] = Array.from(elemento.querySelectorAll<HTMLButtonElement>('button'));

    expect(elemento.querySelector('[role="group"]')?.getAttribute('aria-label')).toBe('Errores pendientes por motivo');
    expect(primera.getAttribute('aria-pressed')).toBe('false');
    expect(primera.querySelector('.cantidad')?.textContent).toBe('1.204');
    expect(primera.querySelector('.sugerencia')?.textContent).toBe('Derivar a sobrante');
    expect(primera.textContent).toContain('Pide acción:');
    expect(segunda.getAttribute('aria-pressed')).toBe('true');
    expect(segunda.textContent).toContain('Filtrando por este grupo');

    primera.click();
    segunda.click();
    expect(elegidos).toEqual(['SIN_REGISTRO', null]);
  });
});
