import { TestBed } from '@angular/core/testing';
import { EstadoVacio, ICONO_DEL_VACIO, lineaDeFiltros, TipoDeVacio } from './estado-vacio';

/** Los iconos pensados para un estado vacío: ninguno de los de lista, como `punto`, que se ve como una «o». */
const ICONOS_PARA_VACIOS = ['bandeja', 'verificacion', 'lupa', 'calendario'];

describe('EstadoVacio (iteración 2, plan 1.1 y 1.2)', () => {
  it('CP-RNF070-34 cada tipo usa un icono pensado para un estado vacío y dice qué pasa y por qué', async () => {
    const tipos = Object.keys(ICONO_DEL_VACIO) as TipoDeVacio[];
    expect(tipos).toEqual(['vacio', 'exito', 'sin-resultados', 'sin-periodo']);

    for (const tipo of tipos) {
      expect(ICONOS_PARA_VACIOS).toContain(ICONO_DEL_VACIO[tipo]);
      const fixture = TestBed.createComponent(EstadoVacio);
      fixture.componentRef.setInput('tipo', tipo);
      fixture.componentRef.setInput('mensaje', 'No hay sobrantes');
      fixture.componentRef.setInput('detalle', 'Aparecen aquí los vales que el liquidador pagó.');
      await fixture.whenStable();
      const vacio = (fixture.nativeElement as HTMLElement).querySelector('[role="status"]');

      expect(vacio?.querySelector('.ico')?.classList).toContain(`ico--${tipo}`);
      expect(vacio?.querySelector('.titulo')?.textContent).toBe('No hay sobrantes');
      expect(vacio?.querySelector('.detalle')?.textContent).toBe('Aparecen aquí los vales que el liquidador pagó.');
    }
  });

  it('CP-RNF070-34 sin detalle, solo el mensaje', async () => {
    const fixture = TestBed.createComponent(EstadoVacio);
    fixture.componentRef.setInput('mensaje', 'No hay sobrantes');
    await fixture.whenStable();

    expect((fixture.nativeElement as HTMLElement).querySelector('.detalle')).toBeNull();
  });

  it('CP-RNF070-34 los filtros activos van en una línea, con mayúscula inicial; sin filtros, nada', () => {
    expect(lineaDeFiltros(['estado «Con error»', 'búsqueda «99999»'])).toBe('Estado «Con error» · búsqueda «99999»');
    expect(lineaDeFiltros([])).toBeNull();
  });
});
