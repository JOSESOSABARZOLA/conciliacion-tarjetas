import { Component, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TestBed } from '@angular/core/testing';
import { MatDialogRef } from '@angular/material/dialog';
import { Subject } from 'rxjs';
import { Diagnostico } from '../diagnostico/diagnostico';
import { Dialogo } from './dialogo';

@Component({
  imports: [Dialogo],
  template: `
    <conc-dialogo #marco titulo="Rechazar el cruce" sobretitulo="Vale V-000501" [ocupado]="ocupado()" [error]="error()">
      @if (conCampo()) {
        <label>Motivo <textarea class="motivo"></textarea></label>
      } @else {
        <p>Se rechaza el cruce.</p>
      }
      <ng-container ngProjectAs="[dialogo-acciones]">
        <button type="button" class="cancelar" (click)="marco.pedirCierre()">Cancelar</button>
        <button type="button" class="boton-peligro">Rechazar</button>
      </ng-container>
    </conc-dialogo>
  `,
})
class Anfitrion {
  readonly ocupado = signal(false);
  readonly conCampo = signal(true);
  readonly error = signal<Diagnostico | null>(null);
}

@Component({
  imports: [Dialogo, ReactiveFormsModule, MatFormFieldModule, MatInputModule],
  template: `
    <form class="dialogo-formulario" [formGroup]="formulario" (ngSubmit)="enviado = formulario.valid">
      <conc-dialogo titulo="Registrar el documento del ERP">
        <mat-form-field>
          <mat-label>Referencia</mat-label>
          <input matInput class="referencia" formControlName="referencia" />
        </mat-form-field>
        <mat-form-field>
          <mat-label>Número de documento (obligatorio)</mat-label>
          <input matInput class="numero" formControlName="numero" />
        </mat-form-field>
        <ng-container ngProjectAs="[dialogo-acciones]">
          <button type="submit" class="registrar">Registrar</button>
        </ng-container>
      </conc-dialogo>
    </form>
  `,
})
class AnfitrionConFormulario {
  enviado = false;
  readonly formulario = new FormGroup({
    referencia: new FormControl(''),
    numero: new FormControl('', { nonNullable: true, validators: Validators.required }),
  });
}

async function abrir(conCampo = true) {
  const cerrar = vi.fn();
  const teclas = new Subject<KeyboardEvent>();
  const velo = new Subject<MouseEvent>();
  TestBed.configureTestingModule({
    providers: [
      { provide: MatDialogRef, useValue: { id: 'conc-dialogo-7', close: cerrar, keydownEvents: () => teclas, backdropClick: () => velo } },
    ],
  });
  const fixture = TestBed.createComponent(Anfitrion);
  fixture.componentInstance.conCampo.set(conCampo);
  document.body.appendChild(fixture.nativeElement);
  await fixture.whenStable();
  const elemento = fixture.nativeElement as HTMLElement;
  const escape = async () => {
    teclas.next(new KeyboardEvent('keydown', { key: 'Escape' }));
    await fixture.whenStable();
  };
  return { fixture, elemento, cerrar, escape, velo };
}

describe('conc-dialogo (UXC-38; N-01, AP-472)', () => {
  it('CP-RNF070-185 encabezado con sobretítulo, título enlazado por su id y cerrar con nombre; acciones al pie', async () => {
    const { elemento } = await abrir();
    expect(elemento.querySelector('.sobretitulo')?.textContent).toBe('Vale V-000501');
    const titulo = elemento.querySelector('h2');
    expect(titulo?.textContent).toBe('Rechazar el cruce');
    expect(titulo?.id).toBe('conc-dialogo-7-titulo');
    expect(elemento.querySelector('header button')?.getAttribute('aria-label')).toBe('Cerrar');
    expect(elemento.querySelector('mat-dialog-actions .cancelar')).not.toBeNull();
  });

  it('CP-RNF070-186 sin texto escrito, Esc y el velo cierran; con texto, avisan dentro de la ventana y no lo pierden', async () => {
    const { fixture, elemento, cerrar, escape, velo } = await abrir();
    await escape();
    expect(cerrar).toHaveBeenCalledTimes(1);

    (elemento.querySelector('.motivo') as HTMLTextAreaElement).value = 'Otra liquidación';
    velo.next(new MouseEvent('click'));
    await fixture.whenStable();
    expect(cerrar).toHaveBeenCalledTimes(1);
    const aviso = elemento.querySelector('conc-alerta');
    expect(aviso?.textContent).toContain('Tiene un texto escrito. Si cierra, se pierde.');
    expect(document.activeElement?.textContent?.trim()).toBe('Seguir escribiendo');

    // Esc con el aviso a la vista es «Seguir escribiendo»: el texto sigue allí
    await escape();
    expect(elemento.querySelector('conc-alerta')).toBeNull();
    expect((elemento.querySelector('.motivo') as HTMLTextAreaElement).value).toBe('Otra liquidación');

    (elemento.querySelector('.cancelar') as HTMLButtonElement).click();
    await fixture.whenStable();
    const descartar = Array.from(elemento.querySelectorAll('conc-alerta button')).find((boton) => boton.textContent?.includes('Descartar'));
    (descartar as HTMLButtonElement).click();
    expect(cerrar).toHaveBeenCalledTimes(2);
  });

  it('CP-RNF070-186 mientras guarda no se cierra; el error del servidor va encima de las acciones', async () => {
    const { fixture, elemento, cerrar, escape, velo } = await abrir(false);
    fixture.componentInstance.ocupado.set(true);
    fixture.componentInstance.error.set({ quePaso: 'El cruce ya cambió.', porQue: null, queHacer: 'Vuelva a cargar la pantalla.', detalles: [] });
    await fixture.whenStable();
    await escape();
    velo.next(new MouseEvent('click'));
    (elemento.querySelector('header button') as HTMLButtonElement).click();
    expect(cerrar).not.toHaveBeenCalled();
    const diagnostico = elemento.querySelector('conc-diagnostico');
    expect(diagnostico?.textContent).toContain('El cruce ya cambió.');
    expect(diagnostico?.compareDocumentPosition(elemento.querySelector('mat-dialog-actions')!)).toBe(Node.DOCUMENT_POSITION_FOLLOWING);
  });

  it('CP-RNF070-187 el foco empieza en el primer campo; sin campos, en la acción segura y nunca en la de peligro', async () => {
    const conCampo = await abrir();
    expect(document.activeElement).toBe(conCampo.elemento.querySelector('.motivo'));
    conCampo.fixture.destroy();
    TestBed.resetTestingModule();

    const sinCampo = await abrir(false);
    expect(document.activeElement).toBe(sinCampo.elemento.querySelector('.cancelar'));
  });

  it('CP-RNF070-197 al enviar con errores, el foco va al primer campo no válido; si es válido, no lo mueve (D-F3-1)', async () => {
    TestBed.configureTestingModule({
      providers: [
        {
          provide: MatDialogRef,
          useValue: { id: 'conc-dialogo-8', close: vi.fn(), keydownEvents: () => new Subject(), backdropClick: () => new Subject() },
        },
      ],
    });
    const fixture = TestBed.createComponent(AnfitrionConFormulario);
    document.body.appendChild(fixture.nativeElement);
    await fixture.whenStable();
    const elemento = fixture.nativeElement as HTMLElement;
    const registrar = elemento.querySelector('.registrar') as HTMLButtonElement;

    registrar.focus();
    registrar.click();
    await fixture.whenStable();
    expect(fixture.componentInstance.enviado).toBe(false);
    expect(document.activeElement).toBe(elemento.querySelector('.numero'));

    fixture.componentInstance.formulario.controls.numero.setValue('DOC-SINT-1');
    registrar.focus();
    registrar.click();
    await fixture.whenStable();
    expect(fixture.componentInstance.enviado).toBe(true);
    expect(document.activeElement).toBe(registrar);
    fixture.destroy();
  });
});
