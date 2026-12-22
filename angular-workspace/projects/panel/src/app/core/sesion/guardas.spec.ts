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

async function evaluar(url = '/carga'): Promise<boolean | UrlTree> {
  const guarda = conRol(OPERAN);
  return (await TestBed.runInInjectionContext(() =>
    guarda({} as ActivatedRouteSnapshot, { url } as RouterStateSnapshot),
  )) as boolean | UrlTree;
}

const AUDITOR: UsuarioActual = { id: 1, nombre: 'Prueba', email: 'auditor@sintetico.invalid', rol: 'AUDITOR', bancosPreferidos: [], cambiarClave: false };

describe('conRol', () => {
  it('CP-058-01-4 un rol sin permiso va a «Acceso denegado»', async () => {
    conUsuario(AUDITOR);
    const resultado = await evaluar();
    expect(TestBed.inject(Router).serializeUrl(resultado as UrlTree)).toBe('/sin-acceso');
  });

  it('CP-RNF070-76 sin sesión va al acceso con la pantalla pedida, para volver a ella al entrar (NAV-5)', async () => {
    conUsuario(null);
    const resultado = await evaluar('/errores/7?rastro=3');
    expect(TestBed.inject(Router).serializeUrl(resultado as UrlTree)).toBe('/acceso?returnUrl=%2Ferrores%2F7%3Frastro%3D3');
  });

  it('sin sesión y sin pantalla pedida, o pidiendo el resumen, va al acceso sin más', async () => {
    conUsuario(null);
    for (const url of ['/', '/dashboard']) {
      expect(TestBed.inject(Router).serializeUrl((await evaluar(url)) as UrlTree)).toBe('/acceso');
    }
  });

  it('CP-057-01-10 con una contraseña temporal va primero a cambiarla, aunque el rol tenga permiso', async () => {
    conUsuario({ ...AUDITOR, rol: 'ANALISTA', cambiarClave: true });
    const resultado = await evaluar();
    expect(TestBed.inject(Router).serializeUrl(resultado as UrlTree)).toBe('/cambiar-clave');
  });

  it('un rol con permiso entra', async () => {
    conUsuario({ ...AUDITOR, rol: 'ANALISTA' });
    expect(await evaluar()).toBe(true);
  });
});
