import { Component, input } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Alerta, AnuncioDeAlerta, PapelDeAlerta } from './alerta';

@Component({
  imports: [Alerta],
  template: `<conc-alerta [papel]="papel()" [anunciar]="anunciar()" [titulo]="titulo()" [cerrable]="cerrable()" (cerrar)="cerradas = cerradas + 1"
    >Texto del aviso<button accion type="button">Ir a la carga</button></conc-alerta
  >`,
})
class Anfitrion {
  readonly papel = input<PapelDeAlerta>('peligro');
  readonly anunciar = input<AnuncioDeAlerta>('no');
  readonly titulo = input<string | null>(null);
  readonly cerrable = input(false);
  cerradas = 0;
}

async function abrir(entradas: Partial<{ papel: PapelDeAlerta; anunciar: AnuncioDeAlerta; titulo: string; cerrable: boolean }>) {
  const fixture = TestBed.createComponent(Anfitrion);
  for (const [clave, valor] of Object.entries(entradas)) {
    fixture.componentRef.setInput(clave, valor);
  }
  await fixture.whenStable();
  return { fixture, elemento: fixture.nativeElement as HTMLElement };
}

describe('Alerta (UXC-09)', () => {
  it('CP-RNF070-89 lleva icono, título y texto con su papel; el título le da nombre', async () => {
    const { elemento } = await abrir({ papel: 'advertencia', titulo: 'El corte queda incompleto' });
    const alerta = elemento.querySelector('.alerta') as HTMLElement;

    expect(alerta.classList).toContain('alerta--advertencia');
    expect(alerta.querySelector('conc-icono')?.getAttribute('aria-hidden')).toBe('true');
    const titulo = alerta.querySelector('.titulo') as HTMLElement;
    expect(titulo.textContent).toBe('El corte queda incompleto');
    expect(alerta.getAttribute('aria-labelledby')).toBe(titulo.id);
    expect(alerta.querySelector('.texto')?.textContent).toContain('Texto del aviso');
    expect(alerta.querySelector('.accion button')?.textContent).toBe('Ir a la carga');
  });

  it('CP-RNF070-89 se anuncia como estado o como alerta solo cuando se pide; si no, es una nota', async () => {
    for (const [anunciar, rol] of [
      ['no', 'note'],
      ['estado', 'status'],
      ['alerta', 'alert'],
    ] as const) {
      const { elemento } = await abrir({ anunciar });
      expect(elemento.querySelector('.alerta')?.getAttribute('role'), anunciar).toBe(rol);
    }
  });

  it('CP-RNF070-89 solo se cierra si es cerrable, con un botón que dice qué cierra', async () => {
    const sinCerrar = await abrir({});
    expect(sinCerrar.elemento.querySelector('.cerrar')).toBeNull();

    const { fixture, elemento } = await abrir({ papel: 'informacion', titulo: 'Novedad', cerrable: true });
    const cerrar = elemento.querySelector('.cerrar') as HTMLButtonElement;
    expect(cerrar.getAttribute('aria-label')).toBe('Cerrar el aviso: Novedad');
    cerrar.click();
    expect(fixture.componentInstance.cerradas).toBe(1);
  });

  it('CP-RNF070-89 como sección de la pantalla, su título es un encabezado', async () => {
    const fixture = TestBed.createComponent(Alerta);
    fixture.componentRef.setInput('papel', 'exito');
    fixture.componentRef.setInput('titulo', 'Archivo cargado');
    fixture.componentRef.setInput('encabezado', 2);
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).querySelector('h2.titulo')?.textContent).toBe('Archivo cargado');
  });
});

