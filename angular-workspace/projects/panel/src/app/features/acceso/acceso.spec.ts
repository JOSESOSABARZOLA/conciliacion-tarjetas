import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Acceso } from './acceso';

describe('Acceso', () => {
  it('al enviar el formulario pide el inicio de sesión al backend, sin recargar la página', async () => {
    await TestBed.configureTestingModule({
      imports: [Acceso],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    const fixture = TestBed.createComponent(Acceso);
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;
    const entrada = elemento.querySelector('input') as HTMLInputElement;
    entrada.value = 'analista@sintetico.invalid';
    entrada.dispatchEvent(new Event('input'));

    const envio = new Event('submit', { cancelable: true });
    elemento.querySelector('form')?.dispatchEvent(envio);

    expect(envio.defaultPrevented).toBe(true);
    const login = TestBed.inject(HttpTestingController).expectOne('/api/v1/auth/login');
    expect(login.request.method).toBe('POST');
    expect(login.request.body).toEqual({ email: 'analista@sintetico.invalid' });
  });
});
