import { BreakpointObserver } from '@angular/cdk/layout';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { Pasos } from './pasos';

/** Una ruta para cualquier dirección: los enlaces que se pulsan navegan sin error. */
const RUTAS = [{ path: '**', children: [] }];

describe('Pasos (rediseño, plan §6; AP-325)', () => {
  it('CP-RNF070-5 cada paso dice su estado en texto, el actual lleva aria-current y el listo, su enlace de consulta', async () => {
    TestBed.configureTestingModule({ providers: [provideRouter(RUTAS)] });
    const fixture = TestBed.createComponent(Pasos);
    fixture.componentRef.setInput('pasos', [
      {
        titulo: 'Preparar',
        detalle: 'Preparado · 19 vales',
        estado: 'hecho',
        textoDelEstado: 'Lista',
        enlace: { texto: 'Ver el estado de cuenta', ruta: '/cortes/7/estado-cuenta' },
      },
      { titulo: 'Decidir con el banco', detalle: 'Paso actual', estado: 'en-curso' },
      { titulo: 'Conciliar con las cuentas por cobrar', detalle: 'Se habilita al decidir con el banco', estado: 'bloqueado' },
    ]);
    await fixture.whenStable();
    const pasos = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('li'));

    expect(pasos.map((paso) => paso.querySelector('.titulo')?.textContent?.trim())).toEqual([
      'Lista: 1. Preparar',
      'Paso actual: 2. Decidir con el banco',
      'Bloqueado: 3. Conciliar con las cuentas por cobrar',
    ]);
    expect(pasos.map((paso) => paso.getAttribute('aria-current'))).toEqual([null, 'step', null]);
    expect(pasos[0].querySelector('a')?.getAttribute('href')).toBe('/cortes/7/estado-cuenta');
    expect(pasos[0].querySelector('.detalle')?.textContent).toBe('Preparado · 19 vales');
    expect(pasos[2].querySelector('.detalle')?.textContent).toBe('Se habilita al decidir con el banco');
    // Ni el actual ni el bloqueado llevan acciones: la del actual va fuera de la franja
    expect(pasos[1].querySelector('a, button')).toBeNull();
    expect(pasos[2].querySelector('a, button')).toBeNull();
  });

  it('CP-RNF070-65 un enlace a una sección de la misma pantalla lleva la vista a su título y le pasa el foco', async () => {
    TestBed.configureTestingModule({ providers: [provideRouter(RUTAS)] });
    const destino = document.createElement('h2');
    destino.id = 'titulo-historial';
    destino.tabIndex = -1;
    destino.scrollIntoView = vi.fn();
    document.body.appendChild(destino);
    const fixture = TestBed.createComponent(Pasos);
    fixture.componentRef.setInput('pasos', [
      {
        titulo: 'Preparar',
        estado: 'hecho',
        enlace: { texto: 'Ver la corrida 3', ruta: ['/cortes', 7], fragmento: 'titulo-historial' },
      },
    ]);
    await fixture.whenStable();

    const enlace = (fixture.nativeElement as HTMLElement).querySelector('a') as HTMLAnchorElement;
    expect(enlace.getAttribute('href')).toBe('/cortes/7#titulo-historial');
    enlace.click();

    expect(destino.scrollIntoView).toHaveBeenCalled();
    expect(document.activeElement).toBe(destino);
    destino.remove();
  });

  it('CP-RNF070-301 en una línea dice la etapa actual o que todas están listas, y despliega las demás (M11)', async () => {
    TestBed.configureTestingModule({ providers: [
        provideRouter(RUTAS),
        { provide: BreakpointObserver, useValue: { observe: () => of({ matches: true, breakpoints: {} }) } },
      ] });
    const fixture = TestBed.createComponent(Pasos);
    fixture.componentRef.setInput('pasos', [
      { titulo: 'Preparar', estado: 'hecho' },
      { titulo: 'Cerrar el corte', estado: 'en-curso' },
    ]);
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;
    const linea = elemento.querySelector('button.linea') as HTMLButtonElement;
    expect(linea.querySelector('.texto-de-la-linea')?.textContent).toBe('Etapa 2 de 2: Cerrar el corte');
    expect(linea.getAttribute('aria-expanded')).toBe('false');
    linea.click();
    await fixture.whenStable();
    expect(linea.getAttribute('aria-expanded')).toBe('true');
    expect(elemento.querySelector('.pasos')?.classList).not.toContain('plegados');

    fixture.componentRef.setInput('pasos', [
      { titulo: 'Preparar', estado: 'hecho' },
      { titulo: 'Cerrar el corte', estado: 'hecho' },
    ]);
    await fixture.whenStable();
    expect(linea.querySelector('.texto-de-la-linea')?.textContent).toBe('Las 2 etapas están listas');
  });
});
