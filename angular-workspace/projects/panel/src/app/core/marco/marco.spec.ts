import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { UsuarioActual } from '../api/contrato';
import { Sesion } from '../sesion/sesion';
import { Marco } from './marco';

@Component({ template: '' })
class Vacia {}

async function marcoCon(rol: string | null, url: string | null = null) {
  const usuario = signal<UsuarioActual | null>(
    rol === null ? null : ({ id: 1, nombre: 'Persona de prueba', email: 'p@sintetico.invalid', rol } as UsuarioActual),
  );
  const cerrar = vi.fn().mockResolvedValue(undefined);
  await TestBed.configureTestingModule({
    imports: [Marco],
    providers: [
      provideRouter([
        { path: 'acceso', component: Vacia },
        { path: 'cortes/:corteId', component: Vacia },
      ]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: Sesion, useValue: { usuario, cerrar } },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(Marco);
  if (url) {
    await TestBed.inject(Router).navigateByUrl(url);
  }
  fixture.detectChanges();
  await fixture.whenStable();
  fixture.detectChanges();
  return { elemento: fixture.nativeElement as HTMLElement, cerrar };
}

function enlaces(elemento: HTMLElement): string[] {
  return Array.from(elemento.querySelectorAll('nav[aria-label="Principal"] a')).map(
    (a) => a.querySelector(':scope > span')?.textContent?.trim() ?? '',
  );
}

describe('Marco (CUI-01)', () => {
  beforeEach(() => sessionStorage.clear());

  it('el analista ve la carga de archivos pero no la auditoría; su nombre y su rol van en la barra', async () => {
    const { elemento } = await marcoCon('ANALISTA');
    expect(enlaces(elemento)[0]).toBe('Resumen');
    expect(enlaces(elemento)).toContain('Carga de archivos');
    expect(enlaces(elemento)).not.toContain('Auditoría');
    expect(elemento.querySelector('.usuario')?.textContent).toContain('Persona de prueba · Analista');
    const grupos = Array.from(elemento.querySelectorAll('.grupo')).map((g) => g.textContent?.trim());
    expect(grupos).toEqual(['Insumos', 'Conciliación', 'Salidas', 'Configuración']);
  });

  it('CP-RNF070-30 las pantallas de un corte están siempre en el menú: sin corte llevan a «Cortes» con la pantalla pedida y lo dicen', async () => {
    const { elemento } = await marcoCon('ANALISTA');
    const errores = enlace(elemento, 'Errores');
    expect(errores.getAttribute('href')).toBe('/corridas?para=errores');
    expect(errores.getAttribute('title')).toBe('Elija primero un corte');
    expect(errores.textContent).toContain('elija primero un corte');
    expect(enlace(elemento, 'Estado de cuenta').getAttribute('href')).toBe('/corridas?para=estado-cuenta');
    expect(enlace(elemento, 'Cruces por confirmar').getAttribute('href')).toBe('/corridas?para=cruces-propuestos');
    expect(enlace(elemento, 'Archivo para el ERP').getAttribute('href')).toBe('/corridas?para=exportacion');
    expect(enlace(elemento, 'Exportables').getAttribute('href')).toBe('/corridas?para=exportables');
    expect(enlace(elemento, 'Cortes').getAttribute('href')).toBe('/corridas');
    // Sin ningún corte abierto, no hay «Último corte abierto» (NAV-3)
    expect(enlaces(elemento)).not.toContain('Último corte abierto');
  });

  it('CP-RNF070-31 dentro de un corte, sus pantallas llevan a ese corte y «Último corte abierto» queda activo; el corte se recuerda', async () => {
    const { elemento } = await marcoCon('AUDITOR', '/cortes/7');
    const delCorte = Array.from(elemento.querySelectorAll<HTMLAnchorElement>('nav[aria-label="Principal"] a'))
      .filter((a) => a.getAttribute('href')?.includes('7'))
      .map((a) => [a.textContent?.trim(), a.getAttribute('href')]);
    expect(delCorte).toEqual([
      ['Último corte abierto', '/cortes/7'],
      ['Estado de cuenta', '/cortes/7/estado-cuenta'],
      ['Errores', '/errores/7'],
      ['Cruces por confirmar', '/cortes/7/cruces-propuestos'],
      ['Exportables', '/cortes/7/exportables'],
    ]);
    expect(enlace(elemento, 'Último corte abierto').getAttribute('aria-current')).toBe('page');
    expect(enlace(elemento, 'Cortes').getAttribute('aria-current')).toBeNull();
    expect(enlace(elemento, 'Errores').getAttribute('aria-current')).toBeNull();
    expect(sessionStorage.getItem('conc.corte-reciente')).toBe('7');
  });

  it('CP-RNF070-50 el logotipo del menú lleva su texto alternativo y el PNG de respaldo', async () => {
    const { elemento } = await marcoCon('ANALISTA');
    expect(elemento.querySelector('.placa img')?.getAttribute('alt')).toBe('Veris');
    // En un <picture>, sin fuente SVG mientras no exista (iteración 2, 1.14)
    expect(elemento.querySelector('.placa picture img')?.getAttribute('src')).toBe('logo-veris.png');
    expect(elemento.querySelector('.placa picture source')).toBeNull();
  });

  it('el auditor ve la auditoría pero no la carga de archivos, y «Salir» cierra la sesión y olvida el corte', async () => {
    sessionStorage.setItem('conc.corte-reciente', '7');
    const { elemento, cerrar } = await marcoCon('AUDITOR');
    expect(enlaces(elemento)).toContain('Auditoría');
    expect(enlaces(elemento)).not.toContain('Carga de archivos');

    (elemento.querySelector('button[aria-label="Salir"]') as HTMLButtonElement).click();
    expect(cerrar).toHaveBeenCalled();
    await vi.waitFor(() => expect(sessionStorage.getItem('conc.corte-reciente')).toBeNull());
  });

  it('sin sesión no hay menú ni botón de salir', async () => {
    const { elemento } = await marcoCon(null);
    expect(elemento.querySelector('nav[aria-label="Principal"]')).toBeNull();
    expect(elemento.querySelector('button[aria-label="Salir"]')).toBeNull();
  });
});

function enlace(elemento: HTMLElement, texto: string): HTMLAnchorElement {
  return Array.from(elemento.querySelectorAll<HTMLAnchorElement>('nav[aria-label="Principal"] a')).find(
    (a) => a.querySelector(':scope > span')?.textContent?.trim() === texto,
  )!;
}
