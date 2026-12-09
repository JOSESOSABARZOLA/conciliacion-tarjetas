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
  return Array.from(elemento.querySelectorAll('nav[aria-label="Principal"] a')).map((a) => a.textContent?.trim() ?? '');
}

describe('Marco (CUI-01)', () => {
  it('el analista ve la carga de archivos pero no la auditoría; su nombre y su rol van en la barra', async () => {
    const { elemento } = await marcoCon('ANALISTA');
    expect(enlaces(elemento)).toContain('Carga de archivos');
    expect(enlaces(elemento)).not.toContain('Auditoría');
    expect(elemento.querySelector('.usuario')?.textContent).toContain('Persona de prueba · Analista');
    const grupos = Array.from(elemento.querySelectorAll('.grupo')).map((g) => g.textContent?.trim());
    expect(grupos).toEqual(['Inicio', 'Insumos', 'Conciliación', 'Salidas', 'Configuración']);
  });

  it('en una pantalla de un corte aparece el grupo «Este corte», con lo que el rol puede abrir de ese corte', async () => {
    const { elemento } = await marcoCon('AUDITOR', '/cortes/7');
    const grupos = Array.from(elemento.querySelectorAll('.grupo')).map((g) => g.textContent?.trim());
    expect(grupos).toEqual(['Inicio', 'Insumos', 'Conciliación', 'Este corte', 'Salidas', 'Configuración']);
    const delCorte = Array.from(elemento.querySelectorAll<HTMLAnchorElement>('nav[aria-label="Principal"] a'))
      .filter((a) => a.getAttribute('href')?.includes('7'))
      .map((a) => [a.textContent?.trim(), a.getAttribute('href')]);
    expect(delCorte).toEqual([
      ['Resumen del corte', '/cortes/7'],
      ['Estado de cuenta', '/cortes/7/estado-cuenta'],
      ['Errores', '/errores/7'],
      ['Cruces por confirmar', '/cortes/7/cruces-propuestos'],
      ['Exportables', '/cortes/7/exportables'],
    ]);
  });

  it('el logotipo del menú lleva su texto alternativo', async () => {
    const { elemento } = await marcoCon('ANALISTA');
    expect(elemento.querySelector('.placa img')?.getAttribute('alt')).toBe('Veris');
  });

  it('el auditor ve la auditoría pero no la carga de archivos, y «Salir» cierra la sesión', async () => {
    const { elemento, cerrar } = await marcoCon('AUDITOR');
    expect(enlaces(elemento)).toContain('Auditoría');
    expect(enlaces(elemento)).not.toContain('Carga de archivos');

    (Array.from(elemento.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Salir') as HTMLButtonElement).click();
    expect(cerrar).toHaveBeenCalled();
  });

  it('sin sesión no hay menú ni botón de salir', async () => {
    const { elemento } = await marcoCon(null);
    expect(elemento.querySelector('nav[aria-label="Principal"]')).toBeNull();
    expect(elemento.textContent).not.toContain('Salir');
  });
});
