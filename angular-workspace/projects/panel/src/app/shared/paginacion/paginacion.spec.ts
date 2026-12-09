import { TestBed } from '@angular/core/testing';
import { MetadatosDePagina, Paginacion } from './paginacion';

function abrir(pagina: MetadatosDePagina) {
  const fixture = TestBed.createComponent(Paginacion);
  fixture.componentRef.setInput('pagina', pagina);
  fixture.componentRef.setInput('nombre', 'vouchers');
  fixture.detectChanges();
  const pedidas: number[] = [];
  fixture.componentInstance.cambio.subscribe((numero) => pedidas.push(numero));
  const elemento = fixture.nativeElement as HTMLElement;
  const boton = (texto: string) =>
    Array.from(elemento.querySelectorAll('button')).find((b) => b.textContent?.includes(texto)) as HTMLButtonElement;
  return { elemento, boton, pedidas };
}

describe('Paginacion (iteración 2, plan 1.9)', () => {
  it('CP-RNF070-42 dice qué elementos se ven, de cuántos y en qué página, con el total del servidor', () => {
    const { elemento, boton, pedidas } = abrir({ page: 1, size: 50, totalElements: 3567, totalPages: 72 });

    expect(elemento.querySelector('nav')?.getAttribute('aria-label')).toBe('Páginas de vouchers');
    expect(elemento.querySelector('.rango')?.textContent).toBe('51–100 de 3.567 vouchers');
    expect(elemento.querySelector('.numero-de-pagina')?.textContent).toBe('Página 2 de 72');
    boton('Anterior').click();
    boton('Siguiente').click();
    expect(pedidas).toEqual([0, 2]);
  });

  it('CP-RNF070-42 en la última página el rango acaba en el total; con una sola página no hay botones; sin nada, no se muestra', () => {
    const ultima = abrir({ page: 71, size: 50, totalElements: 3567, totalPages: 72 });
    expect(ultima.elemento.querySelector('.rango')?.textContent).toBe('3.551–3.567 de 3.567 vouchers');
    expect(ultima.boton('Siguiente').disabled).toBe(true);

    const una = abrir({ page: 0, size: 50, totalElements: 3, totalPages: 1 });
    expect(una.elemento.querySelector('.rango')?.textContent).toBe('1–3 de 3 vouchers');
    expect(una.elemento.querySelectorAll('button').length).toBe(0);

    expect(abrir({ page: 0, size: 50, totalElements: 0, totalPages: 0 }).elemento.querySelector('nav')).toBeNull();
  });
});
