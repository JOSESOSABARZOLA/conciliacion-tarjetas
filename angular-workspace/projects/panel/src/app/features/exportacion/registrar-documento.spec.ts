import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom } from 'rxjs';
import { DatosDelRegistro, DocumentoDelErp, RegistrarDocumento } from './registrar-documento';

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
async function abrir(guardar: DatosDelRegistro['guardar'] = () => Promise.resolve()): Promise<{ respuesta: Promise<DocumentoDelErp | undefined> }> {
  const referencia = TestBed.inject(MatDialog).open<RegistrarDocumento, DatosDelRegistro, DocumentoDelErp>(RegistrarDocumento, {
    data: { archivo: 'CONC-SINT-001.csv', guardar },
  });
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
    expect(errores).toEqual([
      'Escriba el número de documento que dio el ERP: es obligatorio.',
      'Elija la fecha en que el ERP lo importó: es obligatoria.',
    ]);
    expect(document.querySelectorAll('conc-registrar-documento mat-error conc-icono').length).toBe(2);
    expect(document.querySelector('conc-registrar-documento')).not.toBeNull();
  });

  it('CP-RNF070-205 dice sobre qué archivo registra y que no se puede deshacer, antes de los campos (F8, F9 y F13, AP-476)', async () => {
    await abrir();
    const ventana = document.querySelector('conc-registrar-documento') as HTMLElement;
    expect(ventana.querySelector('.sobretitulo')?.textContent?.trim()).toBe('CONC-SINT-001.csv');
    const alerta = ventana.querySelector('conc-alerta') as HTMLElement;
    expect(alerta.querySelector('.titulo')?.textContent?.trim()).toBe('No se puede deshacer');
    expect(alerta.compareDocumentPosition(ventana.querySelector('mat-form-field') as Node) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    const etiquetas = Array.from(ventana.querySelectorAll('mat-label')).map((etiqueta) => etiqueta.textContent?.trim());
    expect(etiquetas).toEqual(['Número de documento (obligatorio)', 'Fecha de importación (obligatorio)']);
    // Sin el asterisco de Material: lo dice la etiqueta
    expect(ventana.querySelector('.mat-mdc-form-field-required-marker')).toBeNull();
    boton('Cancelar').click();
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

  it('CP-RNF070-279 si el registro falla, el error sale dentro y conserva el número y la fecha; dos pulsaciones, una petición (N12)', async () => {
    const guardar = vi.fn().mockRejectedValueOnce({ quePaso: 'El ERP ya usó ese documento.', porQue: null, queHacer: null, detalles: [] });
    await abrir(guardar);
    escribir(campo('Número de documento'), 'DOC-SINT-0042');
    escribir(campo('Fecha de importación'), '17/12/2026');
    boton('Registrar').click();
    boton('Registrar').click();
    await new Promise((listo) => setTimeout(listo, 0));
    TestBed.tick();
    expect(guardar).toHaveBeenCalledTimes(1);
    expect(document.querySelector('conc-registrar-documento conc-diagnostico')?.textContent).toContain('El ERP ya usó ese documento.');
    expect(campo('Número de documento').value).toBe('DOC-SINT-0042');
    expect(campo('Fecha de importación').value).toBe('17/12/2026');
  });

  it('«Cancelar» cierra sin devolver nada', async () => {
    const { respuesta } = await abrir();
    boton('Cancelar').click();
    // «Cancelar» cierra con un texto vacío: la pantalla solo registra si recibe un documento
    expect(await respuesta).toBeFalsy();
  });
});
