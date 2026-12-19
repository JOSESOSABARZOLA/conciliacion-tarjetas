import { BreakpointObserver } from '@angular/cdk/layout';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { of } from 'rxjs';
import { Migas } from './migas';

@Component({ template: '' })
class Vacia {}

describe('Migas en pantalla estrecha (UXC-13; RESPONSIVE_DESIGN §2)', () => {
  it('CP-RNF070-83 por debajo de 720 px, solo «Volver» al nivel anterior, dentro de la navegación de las migas', async () => {
    await TestBed.configureTestingModule({
      imports: [Migas],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([
          { path: 'cortes/:corteId', title: 'Corte', data: { modulo: 'Conciliación' }, component: Vacia },
          { path: 'errores/:corteId', title: 'Errores', data: { modulo: 'Conciliación' }, component: Vacia },
        ]),
        { provide: BreakpointObserver, useValue: { observe: () => of({ matches: true, breakpoints: {} }) } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(Migas);
    await TestBed.inject(Router).navigateByUrl('/errores/7');
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const elemento = fixture.nativeElement as HTMLElement;

    expect(elemento.querySelectorAll('li').length).toBe(0);
    const volver = elemento.querySelector('nav[aria-label="Migas de pan"] a');
    expect(volver?.textContent?.trim()).toBe('‹ Volver a Corte 7');
    expect(volver?.getAttribute('href')).toBe('/cortes/7');
    TestBed.inject(HttpTestingController).match(() => true);
  });
});
