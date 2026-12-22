import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { Acceso } from './acceso';

describe('Acceso', () => {
  it('al enviar el formulario pide el inicio de sesión al backend, sin recargar la página', async () => {
    await TestBed.configureTestingModule({
      imports: [Acceso],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    const fixture = TestBed.createComponent(Acceso);
    TestBed.inject(HttpTestingController).expectOne('/api/v1/auth/modo').flush({ modo: 'PRUEBA' });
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

  it('CP-RNF070-76 al entrar vuelve a la pantalla en que se estaba, y dice que la sesión venció (NAV-5)', async () => {
    await TestBed.configureTestingModule({
      imports: [Acceso],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    const fixture = TestBed.createComponent(Acceso);
    TestBed.inject(HttpTestingController).expectOne('/api/v1/auth/modo').flush({ modo: 'PRUEBA' });
    fixture.componentRef.setInput('returnUrl', '/errores/7?rastro=3');
    fixture.componentRef.setInput('motivo', 'sesion-vencida');
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;
    expect(elemento.querySelector('[role="status"]')?.textContent).toContain('Su sesión venció');
    const navegar = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);

    const entrada = elemento.querySelector('input') as HTMLInputElement;
    entrada.value = 'analista@sintetico.invalid';
    entrada.dispatchEvent(new Event('input'));
    elemento.querySelector('form')?.dispatchEvent(new Event('submit', { cancelable: true }));
    const control = TestBed.inject(HttpTestingController);
    control.expectOne('/api/v1/auth/login').flush({ id: 1, nombre: 'Ana', email: 'a@sintetico.invalid', rol: 'ANALISTA', bancosPreferidos: [], cambiarClave: false });
    await fixture.whenStable();
    control.expectOne('/api/v1/me').flush({ id: 1, nombre: 'Ana', email: 'a@sintetico.invalid', rol: 'ANALISTA', bancosPreferidos: [], cambiarClave: false });
    // La navegación va después de dos esperas encadenadas: se deja correr la cola
    await new Promise((listo) => setTimeout(listo, 0));

    expect(navegar).toHaveBeenCalledWith('/errores/7?rastro=3');
  });

  it('CP-RNF070-76 una vuelta que no es del panel se ignora: al entrar va al resumen', async () => {
    await TestBed.configureTestingModule({
      imports: [Acceso],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    const fixture = TestBed.createComponent(Acceso);
    TestBed.inject(HttpTestingController).expectOne('/api/v1/auth/modo').flush({ modo: 'PRUEBA' });
    fixture.componentRef.setInput('returnUrl', 'https://ejemplo.invalid/');
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;
    expect(elemento.querySelector('[role="status"]')).toBeNull();
    const navegar = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);

    const entrada = elemento.querySelector('input') as HTMLInputElement;
    entrada.value = 'analista@sintetico.invalid';
    entrada.dispatchEvent(new Event('input'));
    elemento.querySelector('form')?.dispatchEvent(new Event('submit', { cancelable: true }));
    const control = TestBed.inject(HttpTestingController);
    control.expectOne('/api/v1/auth/login').flush({ id: 1, nombre: 'Ana', email: 'a@sintetico.invalid', rol: 'ANALISTA', bancosPreferidos: [], cambiarClave: false });
    await fixture.whenStable();
    control.expectOne('/api/v1/me').flush({ id: 1, nombre: 'Ana', email: 'a@sintetico.invalid', rol: 'ANALISTA', bancosPreferidos: [], cambiarClave: false });
    // La navegación va después de dos esperas encadenadas: se deja correr la cola
    await new Promise((listo) => setTimeout(listo, 0));

    expect(navegar).toHaveBeenCalledWith('/dashboard');
  });

  it('CP-057-01-11 con contraseñas pide la contraseña, la envía y, si es temporal, lleva a cambiarla (DEC-075)', async () => {
    await TestBed.configureTestingModule({
      imports: [Acceso],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    const fixture = TestBed.createComponent(Acceso);
    const control = TestBed.inject(HttpTestingController);
    control.expectOne('/api/v1/auth/modo').flush({ modo: 'CONTRASENA', claveLongitudMinima: 12 });
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;
    const navegar = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    expect(elemento.textContent).not.toContain('Acceso de prueba');
    const [correo, clave] = Array.from(elemento.querySelectorAll('input'));
    expect(clave.type).toBe('password');

    // Sin contraseña no se envía
    correo.value = 'analista@sintetico.invalid';
    correo.dispatchEvent(new Event('input'));
    elemento.querySelector('form')?.dispatchEvent(new Event('submit', { cancelable: true }));
    control.expectNone('/api/v1/auth/login');

    clave.value = 'Temporal-Sintetica-1';
    clave.dispatchEvent(new Event('input'));
    elemento.querySelector('form')?.dispatchEvent(new Event('submit', { cancelable: true }));
    const login = control.expectOne('/api/v1/auth/login');
    expect(login.request.body).toEqual({ email: 'analista@sintetico.invalid', password: 'Temporal-Sintetica-1' });
    login.flush({ id: 1, nombre: 'Ana', email: 'a@sintetico.invalid', rol: 'ANALISTA', bancosPreferidos: [], cambiarClave: true });
    await fixture.whenStable();
    control.expectOne('/api/v1/me').flush({ id: 1, nombre: 'Ana', email: 'a@sintetico.invalid', rol: 'ANALISTA', bancosPreferidos: [], cambiarClave: true });
    await new Promise((listo) => setTimeout(listo, 0));

    expect(navegar).toHaveBeenCalledWith(['/cambiar-clave'], { queryParams: { returnUrl: '/dashboard' } });
  });
});
