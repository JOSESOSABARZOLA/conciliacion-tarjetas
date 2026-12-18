import { TestBed } from '@angular/core/testing';
import { Icono, NombreDeIcono } from './icono';

/** Algunos iconos del catálogo, uno por uso: estados, acciones y menú. */
const MUESTRA: NombreDeIcono[] = ['verificacion', 'exclamacion', 'reloj', 'descargar', 'menu', 'cerrar'];

describe('Icono (UXA-24)', () => {
  it('CP-RNF070-69 es decorativo: el lector de pantalla lo ignora y el SVG no recibe el foco', async () => {
    for (const nombre of MUESTRA) {
      const fixture = TestBed.createComponent(Icono);
      fixture.componentRef.setInput('nombre', nombre);
      await fixture.whenStable();
      const anfitrion = fixture.nativeElement as HTMLElement;
      const svg = anfitrion.querySelector('svg');

      expect(anfitrion.getAttribute('aria-hidden')).toBe('true');
      expect(svg?.getAttribute('focusable')).toBe('false');
      // Sigue al texto: su tamaño es relativo y su color, el del texto
      expect(svg?.getAttribute('width')).toBe('1.25em');
      expect(svg?.getAttribute('stroke')).toBe('currentColor');
      // Cada nombre dibuja algo: ninguno del catálogo queda en blanco
      expect(svg?.children.length).toBeGreaterThan(0);
    }
  });
});
