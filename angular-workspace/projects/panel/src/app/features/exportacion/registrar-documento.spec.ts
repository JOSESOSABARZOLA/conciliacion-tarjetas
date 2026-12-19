import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom } from 'rxjs';
import { DocumentoDelErp, RegistrarDocumento } from './registrar-documento';

function campo(etiqueta: string): HTMLInputElement {
  const contenedor = Array.from(document.querySelectorAll('conc-registrar-documento mat-form-field')).find((c) =>
    c.querySelector('mat-label')?.textContent?.includes(etiqueta),
  );
  return contenedor?.querySelector('input') as HTMLInputElement;
}

function escribir(entrada: HTMLInputElement, texto: string): void {
  entrada.value = texto;
  entrada.dispatchEvent(new Event('input'));
  entrada.dispatchEvent(new Event('blur'));
}

function boton(texto: string): HTMLButtonElement {
  return Array.from(document.querySelectorAll<HTMLButtonElement>('conc-registrar-documento button')).find(
    (b) => b.textContent?.trim() === texto,
  ) as HTMLButtonElement;
}

/** Abre el diálogo y espera a que se pinte; devuelve la respuesta por llegar, en un objeto para no esperarla aquí. */
async function abrir(): Promise<{ respuesta: Promise<DocumentoDelErp | undefined> }> {
  const referencia = TestBed.inject(MatDialog).open<RegistrarDocumento, unknown, DocumentoDelErp>(RegistrarDocumento);
  const respuesta = firstValueFrom(referencia.afterClosed());
  await Promise.resolve();
  TestBed.tick();
  return { respuesta };
}

/** UXQ-09: el diálogo que registra el documento contable del ERP (EST-07). */
describe('RegistrarDocumento (EST-07)', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      providers: [{ provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } }],
    }).compileComponents();
  });

  afterEach(() => document.querySelectorAll('.cdk-overlay-container').forEach((capa) => capa.remove()));

  it('CP-RNF075-15 sin número ni fecha no registra y dice qué falta en cada campo', async () => {
    await abrir();
    boton('Registrar').click();
    TestBed.tick();
    const errores = Array.from(document.querySelectorAll('conc-registrar-documento mat-error')).map((e) => e.textContent?.trim());
    expect(errores).toEqual(['Escriba el número de documento.', 'Elija la fecha de importación.']);
    expect(document.querySelector('conc-registrar-documento')).not.toBeNull();
  });

  it('CP-RNF075-15 un número de solo espacios no vale', async () => {
    await abrir();
    escribir(campo('Número de documento'), '   ');
    escribir(campo('Fecha de importación'), '17/12/2026');
    boton('Registrar').click();
    TestBed.tick();
    expect(document.querySelector('conc-registrar-documento')).not.toBeNull();
  });

  it('CP-RNF075-15 devuelve el número sin espacios y la fecha dd/mm/aaaa en el formato de la API', async () => {
    const { respuesta } = await abrir();
    escribir(campo('Número de documento'), '  DOC-SINT-0042 ');
    escribir(campo('Fecha de importación'), '17/12/2026');
    boton('Registrar').click();
    expect(await respuesta).toEqual({ numeroDocumentoErp: 'DOC-SINT-0042', fechaImportacion: '2026-12-17' });
  });

  it('«Cancelar» cierra sin devolver nada', async () => {
    const { respuesta } = await abrir();
    boton('Cancelar').click();
    // «Cancelar» cierra con un texto vacío: la pantalla solo registra si recibe un documento
    expect(await respuesta).toBeFalsy();
  });
});
