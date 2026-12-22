import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { ModoDeAcceso, UsuarioActual } from '../../core/api/contrato';
import { Sesion } from '../../core/sesion/sesion';
import { CambioDeClave } from './cambio-de-clave';

const MODO: ModoDeAcceso = { modo: 'CONTRASENA', claveLongitudMinima: 12 };

async function pantalla(cambiarClave: boolean) {
  const usuario = signal<UsuarioActual | null>({
    id: 1,
    nombre: 'Ana',
    email: 'a@sintetico.invalid',
    rol: 'ANALISTA',
    bancosPreferidos: [],
    cambiarClave,
  });
  const cambiar = vi.fn().mockResolvedValue(undefined);
  const cerrar = vi.fn().mockResolvedValue(undefined);
  await TestBed.configureTestingModule({
    imports: [CambioDeClave],
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      {
        provide: Sesion,
        useValue: { usuario, modo: signal(MODO), cargarModo: () => Promise.resolve(MODO), cambiarClave: cambiar, cerrar },
      },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(CambioDeClave);
  await fixture.whenStable();
  const navegar = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
  const elemento = fixture.nativeElement as HTMLElement;
  const escribir = (valores: string[]) => {
    elemento.querySelectorAll('input').forEach((entrada, i) => {
      entrada.value = valores[i];
      entrada.dispatchEvent(new Event('input'));
    });
  };
  const enviar = async () => {
    elemento.querySelector('form')?.dispatchEvent(new Event('submit', { cancelable: true }));
    await fixture.whenStable();
  };
  return { fixture, elemento, cambiar, cerrar, navegar, escribir, enviar };
}

describe('CambioDeClave (OPA-094; DEC-075)', () => {
  it('CP-057-01-12 cambia la contraseña y sigue al resumen', async () => {
    const { elemento, cambiar, navegar, escribir, enviar } = await pantalla(true);
    expect(elemento.textContent).toContain('en lugar de la temporal');
    escribir(['Temporal-Sintetica-1', 'Nueva-Sintetica-2026', 'Nueva-Sintetica-2026']);
    await enviar();
    expect(cambiar).toHaveBeenCalledWith('Temporal-Sintetica-1', 'Nueva-Sintetica-2026');
    expect(navegar).toHaveBeenCalledWith('/dashboard');
    TestBed.inject(HttpTestingController).verify();
  });

  it('CP-057-01-12 no envía una nueva corta ni una confirmación distinta, y lo dice', async () => {
    const { fixture, elemento, cambiar, escribir, enviar } = await pantalla(true);
    escribir(['Temporal-Sintetica-1', 'corta', 'corta']);
    await enviar();
    fixture.detectChanges();
    expect(elemento.textContent).toContain('al menos 12 caracteres');

    escribir(['Temporal-Sintetica-1', 'Nueva-Sintetica-2026', 'Otra-Sintetica-2026']);
    await enviar();
    fixture.detectChanges();
    expect(elemento.textContent).toContain('No coincide con la contraseña nueva.');
    expect(cambiar).not.toHaveBeenCalled();
  });

  it('CP-057-01-12 si es obligatoria no se puede cancelar: solo salir', async () => {
    const { elemento, cerrar } = await pantalla(true);
    const botones = Array.from(elemento.querySelectorAll('button')).map((boton) => boton.textContent?.trim());
    expect(botones).toContain('Salir');
    expect(botones).not.toContain('Cancelar');
    (Array.from(elemento.querySelectorAll('button')).find((boton) => boton.textContent?.trim() === 'Salir') as HTMLButtonElement).click();
    expect(cerrar).toHaveBeenCalled();
  });
});
