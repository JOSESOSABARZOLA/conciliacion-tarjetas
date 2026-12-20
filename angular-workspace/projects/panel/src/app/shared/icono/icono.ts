import { ChangeDetectionStrategy, Component, input } from '@angular/core';

export type NombreDeIcono =
  | 'verificacion'
  | 'exclamacion'
  | 'interrogacion'
  | 'reloj'
  | 'mas'
  | 'menos'
  | 'flecha'
  | 'candado'
  | 'cruz'
  | 'documento'
  | 'documento-verificado'
  | 'progreso'
  | 'punto'
  | 'menu'
  | 'mas-opciones'
  | 'lupa'
  | 'inicio'
  | 'subir'
  | 'descargar'
  | 'carpeta'
  | 'capas'
  | 'banco'
  | 'enlace'
  | 'salida'
  | 'historial'
  | 'escudo'
  | 'ajustes'
  | 'salir'
  | 'cerrar'
  | 'anterior'
  | 'siguiente'
  | 'alerta'
  | 'bandeja'
  | 'tarjeta'
  | 'calendario'
  | 'informacion'
  | 'copiar';

/**
 * Un icono de trazo propio, en SVG local: ninguno se carga de Internet (UI_DESIGN_GUIDELINES §1; DEC-062). Es decorativo:
 * siempre va con un texto que dice lo mismo, así que el lector de pantalla lo ignora.
 */
@Component({
  selector: 'conc-icono',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { 'aria-hidden': 'true', class: 'icono' },
  template: `
    <svg
      viewBox="0 0 24 24"
      width="1.25em"
      height="1.25em"
      fill="none"
      stroke="currentColor"
      stroke-width="2"
      stroke-linecap="round"
      stroke-linejoin="round"
      focusable="false"
    >
      @switch (nombre()) {
        @case ('verificacion') {
          <circle cx="12" cy="12" r="9" />
          <path d="M8 12.5l2.5 2.5 5.5-6" />
        }
        @case ('exclamacion') {
          <circle cx="12" cy="12" r="9" />
          <path d="M12 7v6M12 16.5v.5" />
        }
        @case ('interrogacion') {
          <circle cx="12" cy="12" r="9" />
          <path d="M9.5 9.5a2.5 2.5 0 1 1 3.5 2.3c-.6.3-1 .8-1 1.5v.7M12 17v.5" />
        }
        @case ('reloj') {
          <circle cx="12" cy="12" r="9" />
          <path d="M12 7v5l3 2" />
        }
        @case ('mas') {
          <circle cx="12" cy="12" r="9" />
          <path d="M12 8v8M8 12h8" />
        }
        @case ('menos') {
          <circle cx="12" cy="12" r="9" />
          <path d="M8 12h8" />
        }
        @case ('flecha') {
          <path d="M4 12h13M12 6l6 6-6 6" />
        }
        @case ('candado') {
          <rect x="5" y="11" width="14" height="9" rx="2" />
          <path d="M8 11V8a4 4 0 0 1 8 0v3" />
        }
        @case ('cruz') {
          <circle cx="12" cy="12" r="9" />
          <path d="M9 9l6 6M15 9l-6 6" />
        }
        @case ('documento') {
          <path d="M7 3h7l4 4v14H7zM14 3v4h4M10 13h5M10 17h5" />
        }
        @case ('documento-verificado') {
          <path d="M7 3h7l4 4v14H7zM14 3v4h4M9.5 14.5l2 2 3.5-4" />
        }
        @case ('progreso') {
          <path d="M12 3a9 9 0 1 1-9 9" />
        }
        @case ('menu') {
          <path d="M4 7h16M4 12h16M4 17h16" />
        }
        @case ('mas-opciones') {
          <path d="M12 6v.5M12 12v.5M12 18v.5" stroke-width="3" />
        }
        @case ('lupa') {
          <circle cx="11" cy="11" r="6" />
          <path d="M15.5 15.5L20 20" />
        }
        @case ('inicio') {
          <path d="M4 11l8-7 8 7v9h-5v-6h-6v6H4z" />
        }
        @case ('subir') {
          <path d="M12 16V4M7 9l5-5 5 5M5 20h14" />
        }
        @case ('descargar') {
          <path d="M12 4v12M7 11l5 5 5-5M5 20h14" />
        }
        @case ('carpeta') {
          <path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z" />
        }
        @case ('capas') {
          <path d="M12 3l9 5-9 5-9-5zM3 13l9 5 9-5" />
        }
        @case ('banco') {
          <path d="M3 10l9-6 9 6M5 10v8M9.5 10v8M14.5 10v8M19 10v8M3 20h18" />
        }
        @case ('enlace') {
          <path d="M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1" />
        }
        @case ('salida') {
          <path d="M7 3h7l4 4v5M14 3v4h4M7 3v18h6M15 18h6M18 15l3 3-3 3" />
        }
        @case ('historial') {
          <path d="M3 12a9 9 0 1 0 3-6.7M3 4v4h4M12 8v4l3 2" />
        }
        @case ('escudo') {
          <path d="M12 3l7 3v6c0 4.5-3 7.5-7 9-4-1.5-7-4.5-7-9V6z" />
        }
        @case ('ajustes') {
          <path d="M4 7h10M18 7h2M4 17h4M12 17h8M14 5v4M8 15v4" />
        }
        @case ('salir') {
          <path d="M15 4h3a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-3M10 8l-4 4 4 4M6 12h10" />
        }
        @case ('cerrar') {
          <path d="M6 6l12 12M18 6L6 18" />
        }
        @case ('anterior') {
          <path d="M15 6l-6 6 6 6" />
        }
        @case ('siguiente') {
          <path d="M9 6l6 6-6 6" />
        }
        @case ('informacion') {
          <circle cx="12" cy="12" r="9" />
          <path d="M12 11v5M12 7.5v.5" />
        }
        @case ('alerta') {
          <path d="M12 4l9 16H3zM12 10v4M12 17v.5" />
        }
        @case ('bandeja') {
          <path d="M4 13l2-8h12l2 8v6H4zM4 13h5l1 2h4l1-2h5" />
        }
        @case ('tarjeta') {
          <path d="M3 6h18v12H3zM3 10h18M7 15h3" />
        }
        @case ('calendario') {
          <path d="M4 5h16v15H4zM4 10h16M9 3v4M15 3v4" />
        }
        @case ('copiar') {
          <path d="M9 9h11v11H9zM5 15H4V4h11v1" />
        }
        @default {
          <circle cx="12" cy="12" r="4" />
        }
      }
    </svg>
  `,
  styles: `
    :host {
      display: inline-flex;
      vertical-align: middle;
      flex: none;
    }
  `,
})
export class Icono {
  readonly nombre = input.required<NombreDeIcono>();
}
