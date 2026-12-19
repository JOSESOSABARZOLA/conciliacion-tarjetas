import { TestBed } from '@angular/core/testing';
import { BarraDeSeleccion } from './barra-de-seleccion';

describe('BarraDeSeleccion (UXC-07; CUI-14)', () => {
  it('CP-RNF070-91 no aparece sin filas elegidas; con ellas, dice cuántas y permite quitarlas', async () => {
    const fixture = TestBed.createComponent(BarraDeSeleccion);
    fixture.componentRef.setInput('nombre', 'errores');
    fixture.componentRef.setInput('cuantos', 0);
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;
    expect(elemento.querySelector('section')).toBeNull();

    let quitadas = 0;
    fixture.componentInstance.quitar.subscribe(() => quitadas++);
    fixture.componentRef.setInput('cuantos', 1234);
    await fixture.whenStable();
    const barra = elemento.querySelector('section') as HTMLElement;
    expect(barra.getAttribute('aria-label')).toBe('Acciones sobre errores elegidos');
    expect(barra.querySelector('[role="status"]')?.textContent).toBe('1.234 elegidos');
    (Array.from(barra.querySelectorAll('button')).find((b) => b.textContent?.includes('Quitar selección')) as HTMLButtonElement).click();
    expect(quitadas).toBe(1);

    fixture.componentRef.setInput('cuantos', 1);
    await fixture.whenStable();
    expect(barra.querySelector('[role="status"]')?.textContent).toBe('1 elegido');
  });
});
