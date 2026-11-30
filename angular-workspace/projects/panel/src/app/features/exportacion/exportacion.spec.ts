import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Exportacion } from './exportacion';

describe('Exportacion', () => {
  it('al enviar el formulario pide el archivo de cuentas por cobrar del corte, sin recargar la página', async () => {
    await TestBed.configureTestingModule({
      imports: [Exportacion],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    const fixture = TestBed.createComponent(Exportacion);
    fixture.componentRef.setInput('corteId', '7');
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;
    const fecha = elemento.querySelector('input[type="date"]') as HTMLInputElement;
    fecha.value = '2026-12-03';
    fecha.dispatchEvent(new Event('input'));

    const envio = new Event('submit', { cancelable: true });
    elemento.querySelector('form')?.dispatchEvent(envio);

    expect(envio.defaultPrevented).toBe(true);
    const generar = TestBed.inject(HttpTestingController).expectOne('/api/v1/exportaciones');
    expect(generar.request.body).toEqual({
      corteId: 7,
      fechaContable: '2026-12-03',
      plantillas: ['CXC'],
      confirmarParcial: false,
    });
  });
});
