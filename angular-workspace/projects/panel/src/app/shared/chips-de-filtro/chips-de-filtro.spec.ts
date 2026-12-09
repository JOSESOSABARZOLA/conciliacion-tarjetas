import { TestBed } from '@angular/core/testing';
import { ChipsDeFiltro } from './chips-de-filtro';

async function chips(elegido: string) {
  const fixture = TestBed.createComponent(ChipsDeFiltro);
  fixture.componentRef.setInput('etiqueta', 'Filtrar por estado');
  fixture.componentRef.setInput('opciones', [
    { valor: '', texto: 'Todos', conteo: 19 },
    { valor: 'CONCILIADA', texto: 'Conciliado', conteo: 5 },
    { valor: 'ERROR', texto: 'Con error' },
  ]);
  fixture.componentRef.setInput('elegido', elegido);
  const elegidos: string[] = [];
  fixture.componentInstance.cambio.subscribe((valor) => elegidos.push(valor));
  await fixture.whenStable();
  const elemento = fixture.nativeElement as HTMLElement;
  return { elemento, elegidos, botones: Array.from(elemento.querySelectorAll('button')) };
}

describe('ChipsDeFiltro (rediseño, plan §6)', () => {
  it('CP-RNF070-2 marca el elegido con aria-pressed dentro de un grupo con nombre', async () => {
    const { elemento, botones } = await chips('CONCILIADA');
    expect(elemento.querySelector('[role="group"]')?.getAttribute('aria-label')).toBe('Filtrar por estado');
    expect(botones.map((b) => b.getAttribute('aria-pressed'))).toEqual(['false', 'true', 'false']);
  });

  it('muestra el conteo solo cuando lo trae la opción, sin contar nada', async () => {
    const { botones } = await chips('');
    expect(botones.map((b) => b.querySelector('.conteo')?.textContent ?? null)).toEqual(['19', '5', null]);
  });

  it('avisa del cambio al elegir otro, y no al volver a pulsar el elegido', async () => {
    const { botones, elegidos } = await chips('');
    botones[2].click();
    botones[0].click();
    expect(elegidos).toEqual(['ERROR']);
  });
});
