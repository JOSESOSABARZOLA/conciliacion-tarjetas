import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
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
      { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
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

  it('CP-RNF070-280 desactivar se confirma y, si falla, lo dice dentro; a uno mismo no se le ofrece, ni va en «Editar» (N12)', async () => {
    const { fixture, control, elemento } = await pantalla();
    const accion = (nombre: string) => elemento.querySelector<HTMLButtonElement>(`button[aria-label="${nombre}"]`);
    expect(accion('Desactivar a Administración')).toBeNull();
    expect(accion('Reactivar a Leo')).not.toBeNull();
    accion('Desactivar a Ana')?.click();
    await fixture.whenStable();
    const ventana = document.querySelector('conc-confirmacion') as HTMLElement;
    expect(ventana.textContent).toContain('Deja de poder entrar al panel. Sus registros y su auditoría se conservan.');
    const desactivar = Array.from(ventana.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Desactivar') as HTMLButtonElement;
    desactivar.click();
    const primera = control.expectOne('/api/v1/usuarios/2');
    expect(primera.request.body).toEqual({ activo: false });
    primera.flush({ status: 409, quePaso: 'No se pudo desactivar.' }, { status: 409, statusText: 'Conflict' });
    await new Promise((listo) => setTimeout(listo, 0));
    await fixture.whenStable();
    expect(ventana.querySelector('conc-diagnostico')?.textContent).toContain('No se pudo desactivar.');
    desactivar.click();
    control.expectOne('/api/v1/usuarios/2').flush({ ...LISTA[1], activo: false });
    await new Promise((listo) => setTimeout(listo, 0));
    await fixture.whenStable();
    control.expectOne('/api/v1/usuarios').flush(LISTA);
    await fixture.whenStable();
    expect(elemento.textContent).toContain('Ana ya no puede entrar al panel.');
    TestBed.inject(MatDialog).closeAll();
  });

  it('CP-RNF070-302 «Reactivar» se confirma con su pregunta, y la acción de acceso va antes de «Editar» (M19)', async () => {
    const { fixture, control, elemento } = await pantalla();
    const acciones = Array.from(elemento.querySelectorAll('tbody tr')).map((fila) =>
      Array.from(fila.querySelectorAll('td.acciones button')).map((boton) => boton.textContent?.trim()),
    );
    expect(acciones).toEqual([
      ['Editar', 'Contraseña temporal'],
      ['Desactivar', 'Editar', 'Contraseña temporal'],
      ['Reactivar', 'Editar', 'Contraseña temporal'],
    ]);
    elemento.querySelector<HTMLButtonElement>('button[aria-label="Reactivar a Leo"]')?.click();
    await fixture.whenStable();
    const ventana = document.querySelector('conc-confirmacion') as HTMLElement;
    expect(ventana.textContent).toContain('¿Reactivar a Leo?');
    expect(ventana.querySelector('.boton-peligro')).toBeNull();
    Array.from(ventana.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Reactivar')?.click();
    expect(control.expectOne('/api/v1/usuarios/3').request.body).toEqual({ activo: true });
    TestBed.inject(MatDialog).closeAll();
  });

  it('CP-RNF070-281 «Editar» sin cambiar nada se cierra sin avisar; con un cambio, avisa (N12)', async () => {
    const { fixture, elemento } = await pantalla();
    const editar = async (): Promise<HTMLElement> => {
      elemento.querySelector<HTMLButtonElement>('button[aria-label="Editar a Ana"]')?.click();
      await fixture.whenStable();
      return document.querySelector('conc-dialogo-de-usuario') as HTMLElement;
    };
    const cancelar = async (ventana: HTMLElement): Promise<void> => {
      Array.from(ventana.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Cancelar')?.click();
      await fixture.whenStable();
      await new Promise((listo) => setTimeout(listo, 0));
    };
    let ventana = await editar();
    expect(ventana.querySelector('mat-checkbox')).toBeNull();
    await cancelar(ventana);
    expect(document.querySelector('conc-dialogo-de-usuario')).toBeNull();

    ventana = await editar();
    const correo = ventana.querySelector('input[type="email"]') as HTMLInputElement;
    correo.value = 'otra@sintetico.invalid';
    correo.dispatchEvent(new Event('input'));
    await cancelar(ventana);
    expect(ventana.textContent).toContain('Tiene un texto escrito');
    TestBed.inject(MatDialog).closeAll();
  });
});
