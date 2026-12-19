import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SinAcceso } from './sin-acceso';

describe('SinAcceso', () => {
  it('CP-058-01-3 explica, con trato de usted (UXA-18), que el rol no permite abrir la pantalla y lleva al inicio', async () => {
    await TestBed.configureTestingModule({ imports: [SinAcceso], providers: [provideRouter([])] }).compileComponents();
    const fixture = TestBed.createComponent(SinAcceso);
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;

    expect(elemento.querySelector('h1')?.textContent).toContain('No tiene acceso a esta pantalla');
    expect(elemento.querySelector('a')?.getAttribute('href')).toBe('/dashboard');
  });
});
