import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { FocoAlNavegar } from './foco-al-navegar';

@Component({ template: '<main><h1>Errores</h1><button type="button">Filtrar</button></main>' })
class Errores {}

@Component({ template: '<main><h1>Histórico</h1></main>' })
class Historico {}

async function preparar(): Promise<RouterTestingHarness> {
  TestBed.configureTestingModule({
    providers: [
      provideRouter([
        { path: 'errores', component: Errores },
        { path: 'historico', component: Historico },
      ]),
    ],
  });
  TestBed.inject(FocoAlNavegar).iniciar();
  const harness = await RouterTestingHarness.create();
  document.body.appendChild(harness.fixture.nativeElement as HTMLElement);
  return harness;
}

describe('Foco al navegar (UXK-13; UXA-04)', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => {
    vi.useRealTimers();
    document.body.innerHTML = '';
  });

  it('CP-RNF070-82 al llegar a otra pantalla, el foco va a su título; en la primera carga no se mueve', async () => {
    const harness = await preparar();
    await harness.navigateByUrl('/historico');
    await vi.advanceTimersByTimeAsync(100);
    expect(document.activeElement?.tagName).not.toBe('H1');

    await harness.navigateByUrl('/errores');
    await vi.advanceTimersByTimeAsync(100);
    expect(document.activeElement?.textContent).toBe('Errores');
    expect(document.activeElement?.getAttribute('tabindex')).toBe('-1');
  });

  it('CP-RNF070-82 si solo cambian los filtros de la dirección, el foco se queda donde estaba', async () => {
    const harness = await preparar();
    await harness.navigateByUrl('/historico');
    await harness.navigateByUrl('/errores');
    await vi.advanceTimersByTimeAsync(100);
    const boton = document.querySelector('button') as HTMLButtonElement;
    boton.focus();

    await harness.navigateByUrl('/errores?estado=ABIERTO');
    await vi.advanceTimersByTimeAsync(100);
    expect(document.activeElement).toBe(boton);
  });
});
