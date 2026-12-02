import { TestBed } from '@angular/core/testing';
import { AccionDeFila, AccionesDeFila } from './acciones-de-fila';

async function con(acciones: AccionDeFila[]) {
  await TestBed.configureTestingModule({ imports: [AccionesDeFila] }).compileComponents();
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
    expect(botones[0].getAttribute('aria-label')).toBe('Acciones de el archivo 21');
  });
});
