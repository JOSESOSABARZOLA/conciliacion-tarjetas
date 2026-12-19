import { TestBed } from '@angular/core/testing';
import { BarraDeDescargas } from './barra-de-descargas';

describe('BarraDeDescargas (UXC-31; UXA-21)', () => {
  it('CP-RNF070-97 cada botón dice qué descarga y en qué formato; mientras se prepara, lo dice y no repite la descarga; un error se explica', async () => {
    const fixture = TestBed.createComponent(BarraDeDescargas);
    fixture.componentRef.setInput('descargas', [
      { clave: 'libro', texto: 'Libro de cuadre', formato: 'Excel' },
      { clave: 'plantilla', texto: 'Plantilla de apoyo', formato: 'Excel' },
    ]);
    const pedidas: string[] = [];
    fixture.componentInstance.descargar.subscribe((clave) => pedidas.push(clave));
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;
    const botones = () => Array.from(elemento.querySelectorAll<HTMLButtonElement>('button'));

    expect(botones().map((b) => b.textContent?.trim())).toEqual(['Libro de cuadre (Excel)', 'Plantilla de apoyo (Excel)']);
    botones()[0].click();
    expect(pedidas).toEqual(['libro']);

    fixture.componentRef.setInput('preparando', 'libro');
    await fixture.whenStable();
    expect(botones()[0].textContent?.trim()).toBe('Preparando…');
    expect(botones()[0].getAttribute('aria-disabled')).toBe('true');
    botones()[0].click();
    expect(pedidas).toEqual(['libro']);

    fixture.componentRef.setInput('preparando', null);
    fixture.componentRef.setInput('error', { quePaso: 'No se pudo preparar el libro de cuadre.', porQue: null, queHacer: null, detalles: [] });
    await fixture.whenStable();
    expect(elemento.querySelector('[role="alert"]')?.textContent).toContain('No se pudo preparar el libro de cuadre.');
  });
});
