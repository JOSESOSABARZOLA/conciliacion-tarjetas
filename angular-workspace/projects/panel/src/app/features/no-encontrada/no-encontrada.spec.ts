import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { NoEncontrada } from './no-encontrada';

describe('NoEncontrada', () => {
  it('dice que la página no existe y lleva al inicio (SCR-022)', async () => {
    await TestBed.configureTestingModule({ imports: [NoEncontrada], providers: [provideRouter([])] }).compileComponents();
    const fixture = TestBed.createComponent(NoEncontrada);
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;

    expect(elemento.querySelector('h1')?.textContent).toContain('No encontramos esta página');
    expect(elemento.querySelector('a')?.getAttribute('href')).toBe('/dashboard');
  });
});
