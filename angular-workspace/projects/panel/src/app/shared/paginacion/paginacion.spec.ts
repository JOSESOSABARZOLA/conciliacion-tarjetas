import { TestBed } from '@angular/core/testing';
import { MetadatosDePagina, Paginacion } from './paginacion';

function abrir(pagina: MetadatosDePagina) {
  const fixture = TestBed.createComponent(Paginacion);
  fixture.componentRef.setInput('pagina', pagina);
  fixture.componentRef.setInput('nombre', 'vales');
  fixture.detectChanges();
  const pedidas: number[] = [];
  fixture.componentInstance.cambio.subscribe((numero) => pedidas.push(numero));
  const elemento = fixture.nativeElement as HTMLElement;
  const boton = (texto: string) =>
    Array.from(elemento.querySelectorAll('button')).find((b) =>
      (b.getAttribute('aria-label') ?? b.textContent)?.includes(texto),
    ) as HTMLButtonElement;
  return { fixture, elemento, boton, pedidas };
}

describe('Paginacion (iteración 2, plan 1.9)', () => {
  it('CP-RNF070-42 dice qué elementos se ven, de cuántos y en qué página, con el total del servidor', () => {
    const { elemento, boton, pedidas } = abrir({ page: 1, size: 50, totalElements: 3567, totalPages: 72 });

    expect(elemento.querySelector('nav')?.getAttribute('aria-label')).toBe('Páginas de vales');
    expect(elemento.querySelector('.rango')?.textContent).toBe('51–100 de 3.567 vales');
    expect(elemento.querySelector('.numero-de-pagina')?.textContent).toBe('Página 2 de 72');
    boton('Anterior').click();
    boton('Siguiente').click();
    expect(pedidas).toEqual([0, 2]);
  });

  it('CP-RNF070-42 en la última página el rango acaba en el total; con una sola página no hay botones; sin nada, no se muestra', () => {
    const ultima = abrir({ page: 71, size: 50, totalElements: 3567, totalPages: 72 });
    expect(ultima.elemento.querySelector('.rango')?.textContent).toBe('3.551–3.567 de 3.567 vales');
    // Deshabilitado sin perder el foco, con la página en que está como motivo (UXV-16), y no pide nada
    const siguiente = ultima.boton('Siguiente');
    expect(siguiente.getAttribute('aria-disabled')).toBe('true');
    expect(document.getElementById(siguiente.getAttribute('aria-describedby') ?? '')?.textContent).toBe('Página 72 de 72');
    siguiente.click();
    expect(ultima.pedidas).toEqual([]);

    const una = abrir({ page: 0, size: 50, totalElements: 3, totalPages: 1 });
    expect(una.elemento.querySelector('.rango')?.textContent).toBe('1–3 de 3 vales');
    expect(una.elemento.querySelectorAll('button').length).toBe(0);

    expect(abrir({ page: 0, size: 50, totalElements: 0, totalPages: 0 }).elemento.querySelector('nav')).toBeNull();
  });

  it('CP-RNF070-98 si la pantalla lo pide, se elige el tamaño de página entre 50, 100 y 200 (AP-057 §6.2)', () => {
    const fixture = TestBed.createComponent(Paginacion);
    fixture.componentRef.setInput('pagina', { page: 0, size: 50, totalElements: 3567, totalPages: 72 });
    fixture.componentRef.setInput('nombre', 'vales');
    fixture.detectChanges();
    const elemento = fixture.nativeElement as HTMLElement;
    expect(elemento.querySelector('select')).toBeNull();

    fixture.componentRef.setInput('tamanos', [50, 100, 200]);
    fixture.detectChanges();
    const tamanos: number[] = [];
    fixture.componentInstance.cambioDeTamano.subscribe((tamano) => tamanos.push(tamano));
    const lista = elemento.querySelector('label.tamano select') as HTMLSelectElement;
    expect(elemento.querySelector('label.tamano')?.textContent).toContain('Filas por página');
    expect(Array.from(lista.options).map((opcion) => opcion.value)).toEqual(['50', '100', '200']);
    lista.value = '200';
    lista.dispatchEvent(new Event('change'));
    expect(tamanos).toEqual([200]);
  });

  it('CP-RNF070-263 Primera y Última saltan a los extremos, y con más de cinco páginas se escribe a cuál ir (N09)', () => {
    const { elemento, boton, pedidas } = abrir({ page: 9, size: 50, totalElements: 28534, totalPages: 571 });
    boton('Primera página').click();
    boton('Última página').click();
    expect(pedidas).toEqual([0, 570]);

    const campo = elemento.querySelector('input') as HTMLInputElement;
    expect(campo.getAttribute('aria-label')).toBe('Ir a la página');
    expect(elemento.querySelector('.ir-a')?.textContent?.replace(/\s+/g, ' ').trim()).toBe('Página de 571');
    const escribir = (texto: string) => {
      campo.value = texto;
      campo.dispatchEvent(new Event('change'));
      return campo.value;
    };
    pedidas.length = 0;
    // La que existe; fuera de rango, la más cercana; lo que no es un número, o la misma, no pide nada
    expect(escribir('300')).toBe('300');
    expect(escribir('9999')).toBe('571');
    expect(escribir('0')).toBe('1');
    expect(escribir('-4')).toBe('1');
    expect(escribir('abc')).toBe('10');
    expect(escribir('10')).toBe('10');
    expect(pedidas).toEqual([299, 570, 0, 0]);

    const cinco = abrir({ page: 0, size: 50, totalElements: 250, totalPages: 5 });
    expect(cinco.elemento.querySelector('input')).toBeNull();
    expect(cinco.boton('Primera página').getAttribute('aria-disabled')).toBe('true');
  });

  it('CP-RNF070-264 al cambiar de página, la lista de antes vuelve arriba (N09)', () => {
    const { fixture, elemento } = abrir({ page: 0, size: 50, totalElements: 120, totalPages: 3 });
    const caja = document.createElement('div');
    elemento.before(caja);
    caja.scrollTop = 300;
    fixture.componentRef.setInput('pagina', { page: 0, size: 50, totalElements: 121, totalPages: 3 });
    fixture.detectChanges();
    expect(caja.scrollTop).toBe(300);
    fixture.componentRef.setInput('pagina', { page: 1, size: 50, totalElements: 121, totalPages: 3 });
    fixture.detectChanges();
    expect(caja.scrollTop).toBe(0);
    caja.remove();
  });
});
