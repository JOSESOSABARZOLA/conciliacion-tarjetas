import { BreakpointObserver } from '@angular/cdk/layout';
import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { PanelLateral } from './panel-lateral';

@Component({
  imports: [PanelLateral],
  template: `
    <button type="button" id="abrir" (click)="abierto.set(true)">Ver rastro</button>
    <conc-panel-lateral titulo="Rastro del error" [abierto]="abierto()" (cerrar)="abierto.set(false)">
      <p>Qué pasó</p>
      <button type="button">Tomar</button>
    </conc-panel-lateral>
  `,
})
class Anfitrion {
  readonly abierto = signal(false);
}

@Component({
  imports: [PanelLateral],
  template: `
    <conc-panel-lateral titulo="Rastro del error" [abierto]="true" [amplio]="true">
      <p>Qué pasó</p>
      <button panel-acciones type="button">Tomar el error</button>
    </conc-panel-lateral>
    <conc-panel-lateral titulo="Evento 31" sobretitulo="Detalle del evento" [abierto]="true">
      <p>Sin acciones</p>
    </conc-panel-lateral>
  `,
})
class AnfitrionAmplio {}

async function anfitrion(encima: boolean) {
  TestBed.configureTestingModule({
    providers: [{ provide: BreakpointObserver, useValue: { observe: () => of({ matches: encima, breakpoints: {} }) } }],
  });
  const fixture = TestBed.createComponent(Anfitrion);
  document.body.appendChild(fixture.nativeElement);
  await fixture.whenStable();
  const elemento = fixture.nativeElement as HTMLElement;
  const abrir = elemento.querySelector<HTMLButtonElement>('#abrir') as HTMLButtonElement;
  abrir.focus();
  abrir.click();
  await fixture.whenStable();
  return { fixture, elemento, abrir };
}

describe('PanelLateral (rediseño, plan §6)', () => {
  afterEach(() => document.body.replaceChildren());

  it('CP-RNF070-3 en pantalla ancha es una región con nombre; el foco va a «Cerrar» (F14, AP-476) y al cerrarse vuelve', async () => {
    const { fixture, elemento, abrir } = await anfitrion(false);
    const panel = elemento.querySelector('aside') as HTMLElement;
    expect(panel.getAttribute('role')).toBe('region');
    expect(document.getElementById(panel.getAttribute('aria-labelledby') ?? '')?.textContent).toBe('Rastro del error');
    expect(document.activeElement).toBe(panel.querySelector('button[aria-label="Cerrar el detalle"]'));

    (elemento.querySelector('button[aria-label="Cerrar el detalle"]') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(elemento.querySelector('aside')).toBeNull();
    expect(document.activeElement).toBe(abrir);
  });

  it('CP-RNF070-4 en pantalla estrecha es un diálogo modal con velo, y Esc lo cierra', async () => {
    const { fixture, elemento, abrir } = await anfitrion(true);
    const panel = elemento.querySelector('aside') as HTMLElement;
    expect(panel.getAttribute('role')).toBe('dialog');
    expect(panel.getAttribute('aria-modal')).toBe('true');
    expect(elemento.querySelector('.velo')).not.toBeNull();

    panel.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    await fixture.whenStable();
    expect(elemento.querySelector('aside')).toBeNull();
    expect(document.activeElement).toBe(abrir);
  });
  it('CP-RNF070-145 abierto al llegar, sin nada con el foco, al cerrarse lleva el foco al título de la pantalla (UXQ-04)', async () => {
    TestBed.configureTestingModule({
      providers: [{ provide: BreakpointObserver, useValue: { observe: () => of({ matches: false, breakpoints: {} }) } }],
    });
    const main = document.createElement('main');
    const titulo = document.createElement('h1');
    titulo.textContent = 'Errores';
    main.appendChild(titulo);
    document.body.appendChild(main);
    (document.activeElement as HTMLElement | null)?.blur();
    const fixture = TestBed.createComponent(Anfitrion);
    main.appendChild(fixture.nativeElement);
    fixture.componentInstance.abierto.set(true);
    await fixture.whenStable();
    expect(document.activeElement).toBe(main.querySelector('aside button[aria-label="Cerrar el detalle"]'));

    fixture.componentInstance.abierto.set(false);
    await fixture.whenStable();
    expect(document.activeElement).toBe(titulo);
    expect(titulo.getAttribute('tabindex')).toBe('-1');
  });

  it('CP-RNF070-188 el amplio lleva su clase y las acciones del objeto van al pie; sin acciones, no hay pie (M-01)', async () => {
    TestBed.configureTestingModule({
      providers: [{ provide: BreakpointObserver, useValue: { observe: () => of({ matches: true, breakpoints: {} }) } }],
    });
    const fixture = TestBed.createComponent(AnfitrionAmplio);
    await fixture.whenStable();
    const [amplio, normal] = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('aside'));
    expect(amplio.classList).toContain('panel--amplio');
    expect(normal.classList).not.toContain('panel--amplio');
    expect(amplio.querySelector('footer.pie button')?.textContent).toBe('Tomar el error');
    expect(amplio.querySelector('.cuerpo button')).toBeNull();
    expect(normal.querySelector('footer.pie')?.childElementCount).toBe(0);
  });

  it('CP-RNF070-213 el sobretítulo va en Ayuda delante del nombre, y el título con el paso de las ventanas (F14, AP-476)', async () => {
    TestBed.configureTestingModule({
      providers: [{ provide: BreakpointObserver, useValue: { observe: () => of({ matches: false, breakpoints: {} }) } }],
    });
    const fixture = TestBed.createComponent(AnfitrionAmplio);
    await fixture.whenStable();
    const panel = (fixture.nativeElement as HTMLElement).querySelectorAll('aside')[1];
    const nombre = (panel.getAttribute('aria-labelledby') ?? '')
      .split(' ')
      .map((id) => document.getElementById(id)?.textContent?.trim() ?? fixture.nativeElement.querySelector(`#${id}`)?.textContent?.trim())
      .join(' ');
    expect(nombre).toBe('Detalle del evento Evento 31');
    expect(panel.querySelector('h2')?.classList).toContain('titulo');
    expect(panel.querySelector('h2')?.classList).not.toContain('titulo-seccion');
  });
});

