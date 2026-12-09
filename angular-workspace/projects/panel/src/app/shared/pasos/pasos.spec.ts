import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Pasos } from './pasos';

describe('Pasos (rediseño, plan §6)', () => {
  it('CP-RNF070-5 cada paso dice su estado en texto, el que está en curso es el actual, y el enlace lleva a lo que falta', async () => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(Pasos);
    fixture.componentRef.setInput('pasos', [
      { titulo: 'Preparar', detalle: '19 vales leídos', estado: 'hecho' },
      {
        titulo: 'Decidir con el banco',
        estado: 'en-curso',
        enlace: { texto: '1 liquidación por revisar', ruta: '/cortes/7/estado-cuenta' },
      },
      { titulo: 'Conciliar con las cuentas por cobrar', estado: 'bloqueado' },
      { titulo: 'Cerrar el corte', estado: 'pendiente' },
    ]);
    await fixture.whenStable();
    const pasos = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('li'));

    expect(pasos.map((paso) => paso.querySelector('.titulo')?.textContent?.trim())).toEqual([
      'Listo: 1. Preparar',
      'En curso: 2. Decidir con el banco',
      'Bloqueado: 3. Conciliar con las cuentas por cobrar',
      'Pendiente: 4. Cerrar el corte',
    ]);
    expect(pasos.map((paso) => paso.getAttribute('aria-current'))).toEqual([null, 'step', null, null]);
    expect(pasos[1].querySelector('a')?.getAttribute('href')).toBe('/cortes/7/estado-cuenta');
    expect(pasos[0].querySelector('.detalle')?.textContent).toBe('19 vales leídos');
  });
});
