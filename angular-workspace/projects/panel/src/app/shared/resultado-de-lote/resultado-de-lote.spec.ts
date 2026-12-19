import { TestBed } from '@angular/core/testing';
import { ResultadoDeLote } from './resultado-de-lote';

describe('ResultadoDeLote (UXC-29)', () => {
  it('CP-RNF070-96 dice cuántas se hicieron de las elegidas y cuáles no, con su motivo, como estado anunciado', async () => {
    const fixture = TestBed.createComponent(ResultadoDeLote);
    fixture.componentRef.setInput('accion', 'Se confirmaron');
    fixture.componentRef.setInput('hechas', 10);
    fixture.componentRef.setInput('elegidas', 12);
    fixture.componentRef.setInput('noHechas', [
      { objeto: 'Cruce 45', motivo: 'Ya lo confirmó otra persona.' },
      { objeto: 'Cruce 46', motivo: 'La cuenta por cobrar ya está cruzada con otro vale.' },
    ]);
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;
    const alerta = elemento.querySelector('.alerta') as HTMLElement;

    expect(alerta.getAttribute('role')).toBe('status');
    expect(alerta.classList).toContain('alerta--advertencia');
    expect(alerta.querySelector('.titulo')?.textContent).toBe('Se confirmaron 10 de 12');
    expect(Array.from(alerta.querySelectorAll('li')).map((li) => li.textContent)).toEqual([
      'Cruce 45: Ya lo confirmó otra persona.',
      'Cruce 46: La cuenta por cobrar ya está cruzada con otro vale.',
    ]);

    fixture.componentRef.setInput('hechas', 12);
    fixture.componentRef.setInput('noHechas', []);
    await fixture.whenStable();
    expect(alerta.querySelector('.titulo')?.textContent).toBe('Se confirmaron 12');
    expect(alerta.classList).toContain('alerta--exito');
  });
});
