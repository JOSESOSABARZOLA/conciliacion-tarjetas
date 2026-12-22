import { BreakpointObserver } from '@angular/cdk/layout';
import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { of } from 'rxjs';
import { AccionDeFila, AccionesDeFila, accionesDe } from './acciones-de-fila';

async function con(acciones: AccionDeFila[], estrecha = false) {
  await TestBed.configureTestingModule({
    imports: [AccionesDeFila],
    providers: [
      { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      { provide: BreakpointObserver, useValue: { observe: () => of({ matches: estrecha, breakpoints: {} }), isMatched: () => estrecha } },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(AccionesDeFila);
  fixture.componentRef.setInput('acciones', acciones);
  fixture.componentRef.setInput('fila', 'el archivo 21');
  fixture.detectChanges();
  return fixture.nativeElement as HTMLElement;
}

describe('AccionesDeFila (CUI-09)', () => {
  it('hasta dos acciones van como botones', async () => {
    const ejecutar = vi.fn();
    const elemento = await con([
      { texto: 'Descargar', ejecutar },
      { texto: 'Anular', ejecutar: vi.fn(), destructiva: true },
    ]);
    const botones = Array.from(elemento.querySelectorAll('button')).map((b) => b.textContent?.trim());
    expect(botones).toEqual(['Descargar', 'Anular']);
    (elemento.querySelector('button') as HTMLButtonElement).click();
    expect(ejecutar).toHaveBeenCalled();
  });

  it('con más de dos, un menú «Acciones» con el nombre de la fila para el lector de pantalla', async () => {
    const elemento = await con([
      { texto: 'Uno', ejecutar: vi.fn() },
      { texto: 'Dos', ejecutar: vi.fn() },
      { texto: 'Tres', ejecutar: vi.fn() },
    ]);
    const botones = elemento.querySelectorAll('button');
    expect(botones).toHaveLength(1);
    expect(botones[0].getAttribute('aria-label')).toBe('Acciones del archivo 21');
  });

  it('CP-RNF070-198 en el menú, la acción elegida se ejecuta al cerrarse, con el foco ya en «Acciones» (F2, AP-476)', async () => {
    document.body.innerHTML = '';
    let focoAlEjecutar: Element | null = null;
    const tres = vi.fn(() => (focoAlEjecutar = document.activeElement));
    const elemento = await con([
      { texto: 'Uno', ejecutar: vi.fn() },
      { texto: 'Dos', ejecutar: vi.fn() },
      { texto: 'Tres', ejecutar: tres },
    ]);
    document.body.appendChild(elemento);
    const disparador = elemento.querySelector('button') as HTMLButtonElement;
    disparador.click();
    await TestBed.inject(ApplicationRef).whenStable();
    const opcion = Array.from(document.querySelectorAll<HTMLButtonElement>('.mat-mdc-menu-item')).find(
      (b) => b.textContent?.trim() === 'Tres',
    );
    opcion?.click();
    await TestBed.inject(ApplicationRef).whenStable();
    expect(tres).toHaveBeenCalledTimes(1);
    expect(focoAlEjecutar).toBe(disparador);
  });

  it('CP-RNF070-193 por debajo de 720 px, «Acciones» abre una hoja inferior con su título; elegir cierra y ejecuta (M-06)', async () => {
    const tres = vi.fn();
    const elemento = await con(
      [
        { texto: 'Uno', ejecutar: vi.fn() },
        { texto: 'Dos', ejecutar: vi.fn(), deshabilitada: true },
        { texto: 'Tres', ejecutar: tres, destructiva: true },
      ],
      true,
    );
    const disparador = elemento.querySelector('button') as HTMLButtonElement;
    expect(disparador.getAttribute('aria-haspopup')).toBe('dialog');
    disparador.click();
    await new Promise((resolver) => setTimeout(resolver));

    const hoja = document.querySelector('conc-hoja-de-acciones') as HTMLElement;
    expect(hoja.querySelector('h2')?.textContent).toBe('Acciones del archivo 21');
    const botones = Array.from(hoja.querySelectorAll<HTMLButtonElement>('.lista button'));
    expect(botones.map((boton) => boton.textContent?.trim())).toEqual(['Uno', 'Dos', 'Tres']);
    expect(botones[1].disabled).toBe(true);
    expect(botones[2].classList).toContain('destructiva');

    botones[2].click();
    await vi.waitFor(() => expect(tres).toHaveBeenCalledTimes(1));
  });

  it('CP-RNF070-214 la hoja lleva su asa, el título, «Cerrar» y el foco en la primera opción que responde (F16, AP-476)', async () => {
    const elemento = await con(
      [
        { texto: 'Uno', ejecutar: vi.fn(), deshabilitada: true },
        { texto: 'Dos', ejecutar: vi.fn() },
        { texto: 'Tres', ejecutar: vi.fn() },
      ],
      true,
    );
    (elemento.querySelector('button') as HTMLButtonElement).click();
    await new Promise((resolver) => setTimeout(resolver));

    const hoja = document.querySelector('conc-hoja-de-acciones') as HTMLElement;
    expect(hoja.querySelector('.asa')?.getAttribute('aria-hidden')).toBe('true');
    expect(hoja.querySelector('.cabecera h2')?.textContent).toBe('Acciones del archivo 21');
    const cerrar = hoja.querySelector('button[aria-label="Cerrar"]') as HTMLButtonElement;
    expect(cerrar).not.toBeNull();
    const opciones = hoja.querySelectorAll<HTMLButtonElement>('.lista button');
    await vi.waitFor(() => expect(document.activeElement).toBe(opciones[1]));

    cerrar.click();
    await vi.waitFor(() => expect(document.querySelector('conc-hoja-de-acciones')).toBeNull());
  });

  it('CP-RNF070-224 «Acciones del corte…», con la contracción; sin artículo, «Acciones de …» (F41, AP-485)', () => {
    expect(accionesDe('el corte del 12 al 16-nov-2026')).toBe('Acciones del corte del 12 al 16-nov-2026');
    expect(accionesDe('cxc-sintetica.csv')).toBe('Acciones de cxc-sintetica.csv');
    expect(accionesDe('la fila')).toBe('Acciones de la fila');
  });
});

