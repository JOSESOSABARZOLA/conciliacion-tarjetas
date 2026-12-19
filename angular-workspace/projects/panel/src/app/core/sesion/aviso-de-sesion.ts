import { LiveAnnouncer } from '@angular/cdk/a11y';
import { DestroyRef, effect, inject, Injectable, InjectionToken, Injector, signal, untracked } from '@angular/core';
import type { MatDialogRef } from '@angular/material/dialog';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { SesionApi } from '../api/sesion-api';
import { CorteReciente } from '../marco/corte-reciente';
import { llevarAlAccesoPorVencimiento } from '../http/sesion-vencida';
import type { DialogoDeAvisoDeSesion, RespuestaDelAviso } from './dialogo-de-aviso-de-sesion';
import { Sesion } from './sesion';

/**
 * Cuánto dura la sesión sin actividad: 30 minutos, el vencimiento del servidor mientras VERIS no dé el de su política
 * (Q-82; DEC-021). Es una constante del panel (AP-433, opción b): si el servidor cambia, se cambia también aquí.
 */
export const INACTIVIDAD_MS = 30 * 60_000;

/** Con cuánta antelación se avisa: dos minutos (WCAG 2.2.1 pide al menos 20 segundos). */
export const ANTELACION_MS = 2 * 60_000;

/** Cuándo se anuncia otra vez lo que queda: a los 30 segundos, no cada segundo. */
const ULTIMO_ANUNCIO_MS = 30_000;

/** El canal que comparten las pestañas del panel: la actividad de una cuenta para todas, porque la sesión es una. */
export interface CanalDeSesion {
  postMessage(mensaje: MensajeDeSesion): void;
  addEventListener(tipo: 'message', oyente: (evento: MessageEvent<MensajeDeSesion>) => void): void;
  close(): void;
}

export type MensajeDeSesion = { tipo: 'actividad'; momento: number } | { tipo: 'cerrada' };

/** El `BroadcastChannel` del navegador; sin él, cada pestaña lleva su cuenta. */
export const CANAL_DE_SESION = new InjectionToken<() => CanalDeSesion | null>('canal de la sesión', {
  providedIn: 'root',
  factory: () => () => (typeof BroadcastChannel === 'undefined' ? null : new BroadcastChannel('conc-sesion')),
});

/**
 * UXC-32 (UXQ-05; WCAG 2.2.1): avisa antes de que la sesión venza por inactividad y deja seguir trabajando.
 *
 * El servidor reinicia su cuenta con cada petición que recibe, así que el panel anota cuándo llega cada respuesta de la
 * API (interceptor `actividadDeSesion`) y lo comparte con las demás pestañas. Dos minutos antes del vencimiento abre el
 * aviso; «Seguir trabajando» consulta `/me`, que renueva la sesión. Si llega a cero, se usa el flujo de la sesión vencida
 * (NAV-5): el acceso lo dice y, al entrar, vuelve a la misma pantalla.
 */
@Injectable({ providedIn: 'root' })
export class AvisoDeSesion {
  private readonly sesion = inject(Sesion);
  private readonly api = inject(SesionApi);
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);
  private readonly anunciador = inject(LiveAnnouncer);
  private readonly corteReciente = inject(CorteReciente);
  private readonly crearCanal = inject(CANAL_DE_SESION);
  private readonly destruccion = inject(DestroyRef);

  private canal: CanalDeSesion | null = null;
  private iniciado = false;
  /** Cuándo llegó la última respuesta del servidor, en esta pestaña o en otra. */
  private ultima = Date.now();
  private temporizador: ReturnType<typeof setTimeout> | null = null;
  private abierto: MatDialogRef<DialogoDeAvisoDeSesion, RespuestaDelAviso> | null = null;
  private renovando = false;
  /** Mientras llega el código del aviso, que no va en la carga inicial del panel. */
  private abriendo = false;
  private anunciado = false;
  /** Lo que queda, en milisegundos, mientras el aviso está abierto. */
  private readonly restante = signal(0);

  constructor() {
    // Con sesión, se cuenta; sin ella, nada que avisar
    effect(() => {
      const conSesion = this.sesion.usuario() != null;
      untracked(() => (conSesion ? this.programar() : this.detener()));
    });
  }

  /** Lo llama el marco una vez: escucha a las demás pestañas. */
  iniciar(): void {
    if (this.iniciado) {
      return;
    }
    this.iniciado = true;
    this.canal = this.crearCanal();
    this.canal?.addEventListener('message', (evento) => this.recibir(evento.data));
    this.destruccion.onDestroy(() => {
      this.limpiarTemporizador();
      this.canal?.close();
    });
  }

  /** El servidor acaba de responder: su cuenta vuelve a empezar. */
  registrarActividad(momento = Date.now()): void {
    if (momento <= this.ultima) {
      return;
    }
    this.ultima = momento;
    this.canal?.postMessage({ tipo: 'actividad', momento });
    if (this.sesion.usuario()) {
      this.programar();
    }
  }

  /** La persona cerró la sesión: las demás pestañas también vuelven al acceso. */
  anunciarCierre(): void {
    this.canal?.postMessage({ tipo: 'cerrada' });
  }

  private recibir(mensaje: MensajeDeSesion): void {
    if (mensaje.tipo === 'actividad') {
      if (mensaje.momento > this.ultima) {
        this.ultima = mensaje.momento;
        if (this.sesion.usuario()) {
          this.programar();
        }
      }
      return;
    }
    if (this.sesion.usuario()) {
      this.sesion.olvidar();
      this.corteReciente.olvidar();
      void this.router.navigateByUrl('/acceso');
    }
  }

  /** Revisa en qué punto está la cuenta y deja preparado el siguiente paso. */
  private programar(): void {
    this.limpiarTemporizador();
    const ahora = Date.now();
    const vence = this.ultima + INACTIVIDAD_MS;
    if (ahora >= vence) {
      this.vencer();
      return;
    }
    if (ahora < vence - ANTELACION_MS) {
      this.cerrarAviso('renovada');
      this.temporizador = setTimeout(() => this.programar(), vence - ANTELACION_MS - ahora);
      return;
    }
    this.avisar(vence - ahora);
    // Mientras se avisa, se revisa cada segundo, que es lo que cambia el tiempo restante a la vista
    this.temporizador = setTimeout(() => this.programar(), Math.min(1000, vence - ahora));
  }

  private avisar(restante: number): void {
    this.restante.set(restante);
    if (restante <= ULTIMO_ANUNCIO_MS && !this.anunciado && this.abierto) {
      this.anunciado = true;
      void this.anunciador.announce('Quedan 30 segundos para que se cierre la sesión.', 'assertive');
    }
    if (this.abierto || this.abriendo || this.renovando) {
      return;
    }
    this.abriendo = true;
    // El diálogo y Material se cargan solo cuando hay que avisar: no pesan en la carga inicial del panel
    void import('./dialogo-de-aviso-de-sesion').then(({ abrirAvisoDeSesion }) => {
      this.abriendo = false;
      // Mientras se cargaba, pudo renovarse desde otra pestaña o vencer
      if (!this.enElAviso() || this.abierto) {
        return;
      }
      const alAbrir = this.restante();
      // Si se abre ya con menos de 30 segundos, la descripción del aviso dice lo que queda
      this.anunciado = alAbrir <= ULTIMO_ANUNCIO_MS;
      const referencia = abrirAvisoDeSesion(this.injector, { restante: this.restante.asReadonly(), alAbrir });
      this.abierto = referencia;
      referencia.afterClosed().subscribe((respuesta) => {
        if (this.abierto === referencia) {
          this.abierto = null;
        }
        if (respuesta === 'cerrar') {
          void this.cerrarSesion();
        } else if (respuesta === undefined || respuesta === 'seguir') {
          // Escape o un clic fuera también son presencia: se sigue
          void this.seguir();
        }
      });
    });
  }

  /** Con sesión y dentro de los dos minutos antes del vencimiento. */
  private enElAviso(): boolean {
    const ahora = Date.now();
    const vence = this.ultima + INACTIVIDAD_MS;
    return this.sesion.usuario() != null && ahora >= vence - ANTELACION_MS && ahora < vence;
  }

  private async seguir(): Promise<void> {
    this.renovando = true;
    try {
      // El interceptor ya la registra al llegar; aquí, por si la consulta no pasó por él
      await firstValueFrom(this.api.actual());
      this.registrarActividad();
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 401) {
        this.vencer();
        return;
      }
    } finally {
      this.renovando = false;
    }
    if (this.sesion.usuario()) {
      this.programar();
    }
  }

  private async cerrarSesion(): Promise<void> {
    this.detener();
    try {
      await this.sesion.cerrar();
    } catch {
      // Sin respuesta del servidor, la sesión vencerá sola; el panel ya la olvidó
    }
    this.corteReciente.olvidar();
    this.anunciarCierre();
    await this.router.navigateByUrl('/acceso');
  }

  private vencer(): void {
    this.detener();
    this.sesion.olvidar();
    llevarAlAccesoPorVencimiento(this.router);
  }

  private detener(): void {
    this.limpiarTemporizador();
    this.cerrarAviso('vencida');
  }

  private cerrarAviso(motivo: 'renovada' | 'vencida'): void {
    const referencia = this.abierto;
    this.abierto = null;
    this.anunciado = false;
    referencia?.close(motivo);
  }

  private limpiarTemporizador(): void {
    if (this.temporizador !== null) {
      clearTimeout(this.temporizador);
      this.temporizador = null;
    }
  }
}
