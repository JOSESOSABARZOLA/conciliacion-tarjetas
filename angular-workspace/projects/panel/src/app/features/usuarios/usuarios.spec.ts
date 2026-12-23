import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { ModoDeAcceso, Usuario } from '../../core/api/contrato';
import { Sesion } from '../../core/sesion/sesion';
import { Usuarios } from './usuarios';

const MODO: ModoDeAcceso = { modo: 'CONTRASENA', claveLongitudMinima: 12 };
const LISTA: Usuario[] = [
  { id: 1, email: 'admin@sintetico.invalid', nombre: 'Administración', rol: 'ADMIN', activo: true, bloqueado: false, bloqueadoHasta: null, cambiarClave: false },
  {
    id: 2,
    email: 'ana@sintetico.invalid',
    nombre: 'Ana',
    rol: 'ANALISTA',
    activo: true,
    bloqueado: true,
    bloqueadoHasta: '2026-12-22T15:15:00Z',
    cambiarClave: true,
  },
  { id: 3, email: 'leo@sintetico.invalid', nombre: 'Leo', rol: 'AUDITOR', activo: false, bloqueado: false, bloqueadoHasta: null, cambiarClave: false },
];

async function pantalla(modo: ModoDeAcceso = MODO) {
  await TestBed.configureTestingModule({
    imports: [Usuarios],
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      {
        provide: Sesion,
        useValue: { usuario: signal({ id: 1 }), modo: signal(modo), cargarModo: () => Promise.resolve(modo) },
      },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(Usuarios);
  const control = TestBed.inject(HttpTestingController);
  control.expectOne('/api/v1/usuarios').flush(LISTA);
  await fixture.whenStable();
  fixture.detectChanges();
  return { fixture, control, elemento: fixture.nativeElement as HTMLElement };
}

describe('Usuarios (SCR-020; DEC-075)', () => {
  it('CP-057-01-13 lista los usuarios con su rol y su estado: activo, bloqueado y contraseña por cambiar', async () => {
    const { elemento } = await pantalla();
    const filas = Array.from(elemento.querySelectorAll('tbody tr')).map((fila) => fila.textContent ?? '');
    expect(filas).toHaveLength(3);
    expect(filas[0]).toContain('Administración (usted)');
    expect(filas[1]).toContain('Analista');
    expect(filas[1]).toContain('Bloqueado hasta');
    expect(filas[1]).toContain('Debe cambiar la contraseña');
    expect(filas[2]).toContain('Inactivo');
    expect(elemento.querySelectorAll('button[aria-label^="Dar una contraseña temporal"]')).toHaveLength(3);
  });

  it('CP-057-01-13 sin contraseñas (perfil local) no ofrece la contraseña temporal', async () => {
    const { elemento } = await pantalla({ modo: 'PRUEBA' });
    expect(elemento.querySelectorAll('button[aria-label^="Dar una contraseña temporal"]')).toHaveLength(0);
  });

  it('CP-057-01-14 el alta pide la contraseña temporal y envía el usuario nuevo', async () => {
    const { fixture, control, elemento } = await pantalla();
    (Array.from(elemento.querySelectorAll('button')).find((boton) => boton.textContent?.includes('Nuevo usuario')) as HTMLButtonElement).click();
    await fixture.whenStable();
    const ventana = document.querySelector('conc-dialogo-de-usuario') as HTMLElement;
    expect(ventana).not.toBeNull();
    const entradas = Array.from(ventana.querySelectorAll('input[matinput], input.mat-mdc-input-element')) as HTMLInputElement[];
    const valores = ['Nueva persona', 'nueva@sintetico.invalid', 'Temporal-Sintetica-1'];
    entradas.forEach((entrada, i) => {
      entrada.value = valores[i];
      entrada.dispatchEvent(new Event('input'));
    });
    ventana.querySelector('form')?.dispatchEvent(new Event('submit', { cancelable: true }));
    await fixture.whenStable();

    const alta = control.expectOne((peticion) => peticion.method === 'POST' && peticion.url === '/api/v1/usuarios');
    expect(alta.request.body).toEqual({
      nombre: 'Nueva persona',
      email: 'nueva@sintetico.invalid',
      rol: 'ANALISTA',
      activo: true,
      claveTemporal: 'Temporal-Sintetica-1',
    });
    TestBed.inject(MatDialog).closeAll();
  });
});
