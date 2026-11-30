import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { UsuarioActual } from '../api/contrato';
import { Sesion } from './sesion';

const ANALISTA: UsuarioActual = { id: 7, nombre: 'Analista sintético', email: 'analista@sintetico.invalid', rol: 'ANALISTA', bancosPreferidos: [] };

describe('Sesion', () => {
  let sesion: Sesion;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    sesion = TestBed.inject(Sesion);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('sin sesión en el servidor, no hay usuario', async () => {
    const carga = sesion.cargar();
    http.expectOne('/api/v1/me').flush({ codigo: 'SESION_REQUERIDA' }, { status: 401, statusText: 'Unauthorized' });
    expect(await carga).toBeNull();
    expect(sesion.usuario()).toBeNull();
  });

  it('al iniciar, guarda el usuario y vuelve a consultar para recibir el token antifalsificación nuevo', async () => {
    const inicio = sesion.iniciar('analista@sintetico.invalid');
    const login = http.expectOne('/api/v1/auth/login');
    expect(login.request.body).toEqual({ email: 'analista@sintetico.invalid' });
    login.flush(ANALISTA);
    await Promise.resolve();
    http.expectOne('/api/v1/me').flush(ANALISTA);
    expect(await inicio).toEqual(ANALISTA);
    expect(sesion.tieneRol(['ANALISTA', 'CONTADORA'])).toBe(true);
    expect(sesion.tieneRol(['AUDITOR'])).toBe(false);
  });
});
