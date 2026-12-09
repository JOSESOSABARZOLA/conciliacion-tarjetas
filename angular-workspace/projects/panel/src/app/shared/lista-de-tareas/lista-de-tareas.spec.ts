import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ListaDeTareas } from './lista-de-tareas';

describe('ListaDeTareas (rediseño, plan §6)', () => {
  it('cada tarea dice su tono en texto, su título, su contexto y una acción; el importe solo si viene', async () => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(ListaDeTareas);
    fixture.componentRef.setInput('tareas', [
      {
        icono: 'bandeja',
        tono: 'peligro',
        textoDelTono: 'Por revisar',
        titulo: '5 errores por resolver',
        contexto: 'Liquidador A · corte del 11 al 17-nov-2026',
        importe: null,
        accion: { texto: 'Revisar errores', ruta: ['/errores', 7] },
      },
      {
        icono: 'banco',
        tono: 'advertencia',
        textoDelTono: 'Por revisar',
        titulo: 'Falta el pago de una liquidación',
        contexto: 'Liquidador A',
        importe: '713.30',
        accion: { texto: 'Ver estado de cuenta', ruta: '/cortes/7/estado-cuenta' },
      },
    ]);
    await fixture.whenStable();
    const filas = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('li'));

    expect(filas[0].querySelector('.titulo')?.textContent).toBe('Por revisar: 5 errores por resolver');
    expect(filas[0].querySelector('.importe-de-tarea')).toBeNull();
    expect(filas[0].querySelector('a')?.getAttribute('href')).toBe('/errores/7');
    expect(filas[1].querySelector('.importe-de-tarea')?.textContent).toBe('USD 713,30');
    expect(filas[1].querySelector('a')?.textContent?.trim()).toBe('Ver estado de cuenta');
  });
});
