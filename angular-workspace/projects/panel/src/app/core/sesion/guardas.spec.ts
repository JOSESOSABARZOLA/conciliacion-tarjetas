import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, provideRouter, Router, RouterStateSnapshot, UrlTree } from '@angular/router';
import { UsuarioActual } from '../api/contrato';
import { conRol, OPERAN } from './guardas';
import { Sesion } from './sesion';

function conUsuario(usuario: UsuarioActual | null): void {
  TestBed.configureTestingModule({
    providers: [provideRouter([]), { provide: Sesion, useValue: { cargar: async () => usuario } }],
  });
}

async function evaluar(): Promise<boolean | UrlTree> {
  const guarda = conRol(OPERAN);
  return (await TestBed.runInInjectionContext(() =>
    guarda({} as ActivatedRouteSnapshot, {} as RouterStateSnapshot),
  )) as boolean | UrlTree;
}

const AUDITOR: UsuarioActual = { id: 1, nombre: 'Prueba', email: 'auditor@sintetico.invalid', rol: 'AUDITOR', bancosPreferidos: [] };

describe('conRol', () => {
  it('CP-058-01-4 un rol sin permiso va a «Acceso denegado»', async () => {
    conUsuario(AUDITOR);
    const resultado = await evaluar();
    expect(TestBed.inject(Router).serializeUrl(resultado as UrlTree)).toBe('/sin-acceso');
  });

  it('sin sesión va al acceso', async () => {
    conUsuario(null);
    const resultado = await evaluar();
    expect(TestBed.inject(Router).serializeUrl(resultado as UrlTree)).toBe('/acceso');
  });

  it('un rol con permiso entra', async () => {
    conUsuario({ ...AUDITOR, rol: 'ANALISTA' });
    expect(await evaluar()).toBe(true);
  });
});
