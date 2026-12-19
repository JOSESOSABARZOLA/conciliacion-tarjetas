import { LiveAnnouncer } from '@angular/cdk/a11y';
import { HttpErrorResponse } from '@angular/common/http';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter, Router } from '@angular/router';
import { Subject } from 'rxjs';
import { UsuarioActual } from '../api/contrato';
import { SesionApi } from '../api/sesion-api';
import { ANTELACION_MS, AvisoDeSesion, CANAL_DE_SESION, CanalDeSesion, INACTIVIDAD_MS, MensajeDeSesion } from './aviso-de-sesion';
import { enPalabras, enReloj } from './dialogo-de-aviso-de-sesion';
import { Sesion } from './sesion';

/** Dos pestañas, sin navegador: lo que una envía lo recibe la prueba, y la prueba puede hablar por la otra. */
class CanalFalso implements CanalDeSesion {
  readonly enviados: MensajeDeSesion[] = [];
  private oyente: ((evento: MessageEvent<MensajeDeSesion>) => void) | null = null;

  postMessage(mensaje: MensajeDeSesion): void {
    this.enviados.push(mensaje);
  }

  addEventListener(_tipo: 'message', oyente: (evento: MessageEvent<MensajeDeSesion>) => void): void {
    this.oyente = oyente;
  }

  close(): void {
    this.oyente = null;
  }

  desdeOtraPestana(mensaje: MensajeDeSesion): void {
    this.oyente?.({ data: mensaje } as MessageEvent<MensajeDeSesion>);
  }
}

const MINUTO = 60_000;

function preparar() {
  const usuario = signal<UsuarioActual | null>({ id: 1, nombre: 'Persona de prueba', email: 'p@sintetico.invalid', rol: 'ANALISTA' } as UsuarioActual);
  const canal = new CanalFalso();
  const consultas: Subject<UsuarioActual>[] = [];
  const actual = vi.fn(() => {
    const consulta = new Subject<UsuarioActual>();
    consultas.push(consulta);
    return consulta;
  });
  const cerrar = vi.fn(async () => usuario.set(null));
  const olvidar = vi.fn(() => usuario.set(null));
  const anunciar = vi.fn().mockResolvedValue(undefined);
  TestBed.configureTestingModule({
    providers: [
      provideRouter([]),
      { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      { provide: Sesion, useValue: { usuario, cerrar, olvidar } },
      { provide: SesionApi, useValue: { actual } },
      { provide: CANAL_DE_SESION, useValue: () => canal },
      { provide: LiveAnnouncer, useValue: { announce: anunciar } },
    ],
  });
  const router = TestBed.inject(Router);
  vi.spyOn(router, 'url', 'get').mockReturnValue('/cortes/7/errores?rastro=3');
  const navegar = vi.fn().mockResolvedValue(true);
  router.navigate = navegar;
  const navegarA = vi.fn().mockResolvedValue(true);
  router.navigateByUrl = navegarA;
  const aviso = TestBed.inject(AvisoDeSesion);
  aviso.iniciar();
  TestBed.tick();
  return { aviso, canal, consultas, actual, cerrar, olvidar, anunciar, navegar, navegarA, usuario };
}

/** Adelanta el reloj y deja que Material pinte el diálogo, que lo hace tras una promesa. */
async function avanzar(ms: number): Promise<void> {
  await vi.advanceTimersByTimeAsync(ms);
  await resolverPromesas();
}

function dialogo(): HTMLElement | null {
  return document.querySelector('[role="alertdialog"]');
}

function boton(texto: string): HTMLButtonElement {
  return Array.from(document.querySelectorAll<HTMLButtonElement>('conc-dialogo-de-aviso-de-sesion button')).find(
    (b) => b.textContent?.trim() === texto,
  ) as HTMLButtonElement;
}

/** Deja que terminen las promesas pendientes, como la de la consulta a `/me`. */
async function resolverPromesas(): Promise<void> {
  for (let i = 0; i < 5; i++) {
    await Promise.resolve();
  }
  TestBed.tick();
}

describe('AvisoDeSesion (UXC-32; UXQ-05; WCAG 2.2.1)', () => {
  beforeEach(async () => {
    // El diálogo se carga bajo demanda: ya cargado, la prueba no depende de cuánto tarde en llegar
    await import('./dialogo-de-aviso-de-sesion');
    vi.useFakeTimers();
  });
  afterEach(() => {
    vi.useRealTimers();
    // Lo que deja Material en el documento, para que la prueba siguiente empiece sin diálogos
    document.querySelectorAll('.cdk-overlay-container').forEach((capa) => capa.remove());
  });

  it('CP-RNF070-146 avisa dos minutos antes de los 30 de inactividad, como alertdialog y con el foco en «Seguir trabajando»', async () => {
    preparar();
    await avanzar(INACTIVIDAD_MS - ANTELACION_MS - 1000);
    expect(dialogo()).toBeNull();

    await avanzar(1000);
    const aviso = dialogo();
    expect(aviso).not.toBeNull();
    // Material enlaza el título con el diálogo un momento después de pintarlo
    await avanzar(0);
    const titulo = document.getElementById(aviso?.getAttribute('aria-labelledby') ?? '');
    expect(titulo?.textContent).toContain('Su sesión está por cerrarse');
    const descripcion = document.getElementById(aviso?.getAttribute('aria-describedby') ?? '');
    expect(descripcion?.textContent).toContain('Se cerrará en 2 minutos');
    expect(aviso?.textContent).toContain('Tiempo restante: 2:00');
    expect(document.activeElement).toBe(boton('Seguir trabajando'));

    // El reloj baja cada segundo
    await avanzar(15_000);
    expect(dialogo()?.textContent).toContain('Tiempo restante: 1:45');
  });

  it('CP-RNF070-147 «Seguir trabajando» renueva con /me y la cuenta vuelve a empezar; se puede repetir', async () => {
    const { consultas, actual } = preparar();
    await avanzar(INACTIVIDAD_MS - ANTELACION_MS);
    for (let vez = 1; vez <= 2; vez++) {
      expect(dialogo()).not.toBeNull();
      boton('Seguir trabajando').click();
      await avanzar(0);
      expect(actual).toHaveBeenCalledTimes(vez);
      consultas[vez - 1].next({} as UsuarioActual);
      consultas[vez - 1].complete();
      await resolverPromesas();
      expect(dialogo()).toBeNull();
      // La cuenta empieza otra vez desde la renovación: un segundo antes de los 28 minutos no hay aviso; a los 28, sí
      await avanzar(INACTIVIDAD_MS - ANTELACION_MS - 1000);
      expect(dialogo()).toBeNull();
      await avanzar(1000);
    }
    expect(dialogo()).not.toBeNull();
  });

  it('CP-RNF070-148 anuncia los últimos 30 segundos una vez y, al llegar a cero, va al acceso con «La sesión venció»', async () => {
    const { anunciar, olvidar, navegar } = preparar();
    await avanzar(INACTIVIDAD_MS - ANTELACION_MS);
    await avanzar(ANTELACION_MS - 31_000);
    expect(anunciar).not.toHaveBeenCalled();
    await avanzar(2000);
    expect(anunciar).toHaveBeenCalledTimes(1);
    expect(anunciar).toHaveBeenCalledWith('Quedan 30 segundos para que se cierre la sesión.', 'assertive');

    await avanzar(29_000);
    expect(anunciar).toHaveBeenCalledTimes(1);
    expect(olvidar).toHaveBeenCalled();
    expect(navegar).toHaveBeenCalledWith(['/acceso'], {
      queryParams: { motivo: 'sesion-vencida', returnUrl: '/cortes/7/errores?rastro=3' },
    });
    expect(dialogo()).toBeNull();
  });

  it('CP-RNF070-148 si /me ya no tiene sesión al seguir, va al acceso con «La sesión venció»', async () => {
    const { consultas, olvidar, navegar } = preparar();
    await avanzar(INACTIVIDAD_MS - ANTELACION_MS);
    boton('Seguir trabajando').click();
    await avanzar(0);
    consultas[0].error(new HttpErrorResponse({ status: 401 }));
    await resolverPromesas();
    expect(olvidar).toHaveBeenCalled();
    expect(navegar).toHaveBeenCalledWith(['/acceso'], expect.objectContaining({ queryParams: expect.objectContaining({ motivo: 'sesion-vencida' }) }));
  });

  it('«Cerrar sesión» cierra la de servidor, avisa a las demás pestañas y va al acceso', async () => {
    const { cerrar, canal, navegarA } = preparar();
    await avanzar(INACTIVIDAD_MS - ANTELACION_MS);
    boton('Cerrar sesión').click();
    await avanzar(0);
    await resolverPromesas();
    expect(cerrar).toHaveBeenCalled();
    expect(canal.enviados).toContainEqual({ tipo: 'cerrada' });
    expect(navegarA).toHaveBeenCalledWith('/acceso');
  });

  it('CP-RNF070-149 la actividad de otra pestaña aplaza el aviso y cierra el que estaba abierto', async () => {
    const { aviso, canal } = preparar();
    await avanzar(10 * MINUTO);
    canal.desdeOtraPestana({ tipo: 'actividad', momento: Date.now() });
    await avanzar(INACTIVIDAD_MS - ANTELACION_MS - 1000);
    expect(dialogo()).toBeNull();
    await avanzar(1000);
    expect(dialogo()).not.toBeNull();

    canal.desdeOtraPestana({ tipo: 'actividad', momento: Date.now() });
    await avanzar(0);
    expect(dialogo()).toBeNull();

    // Y lo de esta pestaña se cuenta a las otras
    aviso.registrarActividad(Date.now() + 1);
    expect(canal.enviados.at(-1)).toEqual({ tipo: 'actividad', momento: Date.now() + 1 });
  });

  it('CP-RNF070-149 si otra pestaña cierra la sesión, esta vuelve al acceso', async () => {
    const { canal, olvidar, navegarA } = preparar();
    canal.desdeOtraPestana({ tipo: 'cerrada' });
    expect(olvidar).toHaveBeenCalled();
    expect(navegarA).toHaveBeenCalledWith('/acceso');
  });

  it('sin sesión no avisa', async () => {
    const { usuario } = preparar();
    usuario.set(null);
    TestBed.tick();
    await avanzar(INACTIVIDAD_MS);
    expect(dialogo()).toBeNull();
  });

  it('dice el tiempo en palabras y en reloj, redondeando hacia arriba', async () => {
    expect(enPalabras(120_000)).toBe('2 minutos');
    expect(enPalabras(60_000)).toBe('1 minuto');
    expect(enPalabras(45_200)).toBe('46 segundos');
    expect(enPalabras(1000)).toBe('1 segundo');
    expect(enReloj(120_000)).toBe('2:00');
    expect(enReloj(104_500)).toBe('1:45');
    expect(enReloj(-5)).toBe('0:00');
  });
});
