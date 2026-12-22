import { BreakpointObserver } from '@angular/cdk/layout';
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { Filtros } from './filtros';

async function abrir(activos: string[], estrecha = false) {
  TestBed.configureTestingModule({
    providers: [{ provide: BreakpointObserver, useValue: { observe: () => of({ matches: estrecha, breakpoints: {} }) } }],
  });
  const fixture = TestBed.createComponent(Filtros);
  fixture.componentRef.setInput('etiqueta', 'Filtros de los errores');
  fixture.componentRef.setInput('activos', activos);
  let limpiezas = 0;
  fixture.componentInstance.limpiar.subscribe(() => limpiezas++);
  await fixture.whenStable();
  return { fixture, elemento: fixture.nativeElement as HTMLElement, limpiezas: () => limpiezas };
}

describe('Filtros (UXC-06; UXA-22)', () => {
  it('CP-RNF070-90 sin filtros activos no ofrece limpiar ni anuncia nada', async () => {
    const { elemento } = await abrir([]);
    expect(elemento.querySelector('section')?.getAttribute('aria-label')).toBe('Filtros de los errores');
    expect(elemento.querySelector('.limpiar')).toBeNull();
    expect(elemento.querySelector('[role="status"]')?.textContent).toBe('');
  });

  it('CP-RNF070-90 con filtros activos, los resume en palabras y «Limpiar filtros» avisa a la pantalla', async () => {
    const { elemento, limpiezas } = await abrir(['Estado: Abierto', 'Motivo: Sin registro']);
    expect(elemento.querySelector('[role="status"]')?.textContent).toBe('2 filtros activos: Estado: Abierto · Motivo: Sin registro');
    (elemento.querySelector('.limpiar') as HTMLButtonElement).click();
    expect(limpiezas()).toBe(1);
  });

  it('CP-RNF070-90 por debajo de 720 px, los campos se pliegan tras «Filtros (n)»', async () => {
    const { fixture, elemento } = await abrir(['Estado: Abierto'], true);
    const plegar = elemento.querySelector('.plegar') as HTMLButtonElement;
    const campos = elemento.querySelector('.campos') as HTMLElement;

    expect(plegar.textContent?.trim()).toBe('Filtros (1)');
    expect(plegar.getAttribute('aria-expanded')).toBe('false');
    expect(plegar.getAttribute('aria-controls')).toBe(campos.id);
    expect(campos.hidden).toBe(true);
    plegar.click();
    await fixture.whenStable();
    expect(plegar.getAttribute('aria-expanded')).toBe('true');
    expect(campos.hidden).toBe(false);
  });

  it('CP-RNF070-168 con «quitables», los activos son chips que se quitan uno a uno y el foco pasa al chip que ocupa su lugar (F7, AP-454)', async () => {
    const { fixture, elemento } = await abrir(['Estado: Abierto', 'Motivo: Sin registro']);
    fixture.componentRef.setInput('quitables', true);
    const quitados: number[] = [];
    fixture.componentInstance.quitar.subscribe((indice) => {
      quitados.push(indice);
      fixture.componentRef.setInput('activos', ['Motivo: Sin registro']);
    });
    await fixture.whenStable();
    const chips = () => Array.from(elemento.querySelectorAll<HTMLButtonElement>('.aplicado'));

    expect(chips().map((chip) => chip.getAttribute('aria-label'))).toEqual([
      'Estado: Abierto, quitar este filtro',
      'Motivo: Sin registro, quitar este filtro',
    ]);
    // El resumen se sigue anunciando, solo para el lector: los chips ya lo muestran
    expect(elemento.querySelector('[role="status"]')?.classList).toContain('solo-lector');

    chips()[0].click();
    await fixture.whenStable();
    TestBed.tick();
    expect(quitados).toEqual([0]);
    expect(document.activeElement).toBe(chips()[0]);
    expect(chips()[0].textContent?.trim()).toBe('Motivo: Sin registro');
  });
});
