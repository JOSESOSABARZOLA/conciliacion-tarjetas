import { ChangeDetectionStrategy, Component, input } from '@angular/core';

export type NombreDeIcono =
  | 'verificacion'
  | 'exclamacion'
  | 'interrogacion'
  | 'reloj'
  | 'mas'
  | 'flecha'
  | 'candado'
  | 'cruz'
  | 'documento'
  | 'documento-verificado'
  | 'progreso'
  | 'punto'
  | 'menu'
  | 'mas-opciones'
  | 'lupa';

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
