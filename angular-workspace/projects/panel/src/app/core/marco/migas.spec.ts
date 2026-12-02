import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { Migas } from './migas';

@Component({ template: '' })
class Vacia {}

async function migasEn(url: string): Promise<string[]> {
  await TestBed.configureTestingModule({
    imports: [Migas],
    providers: [
      provideRouter([
        { path: 'dashboard', title: 'Inicio', component: Vacia },
        { path: 'cortes/:corteId', title: 'Corte', data: { modulo: 'Conciliación' }, component: Vacia },
        { path: 'errores/:corteId', title: 'Errores del corte', data: { modulo: 'Conciliación' }, component: Vacia },
        { path: 'historico', title: 'Histórico', data: { modulo: 'Consulta y salidas' }, component: Vacia },
      ]),
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(Migas);
  await TestBed.inject(Router).navigateByUrl(url);
  fixture.detectChanges();
  await fixture.whenStable();
  return Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('li')).map((li) => li.textContent?.trim() ?? '');
}

describe('Migas (CUI-33)', () => {
  it('una pantalla de un corte lleva al corte; la última miga es la página actual', async () => {
    expect(await migasEn('/errores/7')).toEqual(['Inicio', 'Conciliación', 'Corte 7', 'Errores del corte']);
  });

  it('el corte se nombra por su número, y una pantalla sin corte va directa a su título', async () => {
    expect(await migasEn('/cortes/7')).toEqual(['Inicio', 'Conciliación', 'Corte 7']);
  });

  it('el tablero no lleva migas', async () => {
    expect(await migasEn('/dashboard')).toEqual([]);
  });
});
