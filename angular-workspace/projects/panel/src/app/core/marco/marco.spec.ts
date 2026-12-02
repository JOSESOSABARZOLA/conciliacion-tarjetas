import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { UsuarioActual } from '../api/contrato';
import { Sesion } from '../sesion/sesion';
import { Marco } from './marco';

@Component({ template: '' })
class Vacia {}

async function marcoCon(rol: string | null) {
  const usuario = signal<UsuarioActual | null>(
    rol === null ? null : ({ id: 1, nombre: 'Persona de prueba', email: 'p@sintetico.invalid', rol } as UsuarioActual),
  );
  const cerrar = vi.fn().mockResolvedValue(undefined);
  await TestBed.configureTestingModule({
    imports: [Marco],
    providers: [provideRouter([{ path: 'acceso', component: Vacia }]), { provide: Sesion, useValue: { usuario, cerrar } }],
  }).compileComponents();
  const fixture = TestBed.createComponent(Marco);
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
    expect(grupos).toEqual(['Inicio', 'Insumos', 'Conciliación', 'Consulta y salidas', 'Configuración']);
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
