import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ArchivoRecibido } from '../../core/api/contrato';
import { AnularArchivo } from './anular-archivo';

const ENTREGA: ArchivoRecibido = {
  id: 5,
  bancoId: 1,
  bankPackId: 3,
  tipo: 'LIQUIDACION',
  origen: 'CARGA_MANUAL',
  descargaRpaId: null,
  nombreOriginal: 'entrega.zip',
  hashSha256: 'b'.repeat(64),
  tamanoBytes: 4096,
  archivoPadreId: null,
  estado: 'PROCESADO',
  errorDetalle: null,
  totalRegistros: null,
  totalMonto: null,
  recibidoAt: '2026-12-01T09:00:00-05:00',
  procesadoAt: null,
  cargadoPor: 'Prueba ANALISTA',
  corridaIds: [],
};

async function abrir() {
  const anulado = vi.fn();
  const cancelado = vi.fn();
  await TestBed.configureTestingModule({
    imports: [AnularArchivo],
    providers: [provideHttpClient(), provideHttpClientTesting()],
  }).compileComponents();
  const fixture = TestBed.createComponent(AnularArchivo);
  fixture.componentRef.setInput('datos', { archivo: ENTREGA, liquidador: 'Liquidador A', tipo: 'Liquidación del liquidador', puedeAnular: true });
  fixture.componentInstance.anulado.subscribe(anulado);
  fixture.componentInstance.cancelar.subscribe(cancelado);
  document.body.appendChild(fixture.nativeElement);
  await fixture.whenStable();
  const elemento = fixture.nativeElement as HTMLElement;
  const escribir = (texto: string): void => {
    const campo = elemento.querySelector('textarea') as HTMLTextAreaElement;
    campo.value = texto;
    campo.dispatchEvent(new Event('input'));
  };
  const confirmar = async (): Promise<void> => {
    (elemento.querySelector('button[type="submit"]') as HTMLButtonElement).click();
    await fixture.whenStable();
  };
  return { fixture, elemento, anulado, cancelado, escribir, confirmar, http: TestBed.inject(HttpTestingController) };
}

describe('AnularArchivo (UXM-21; UXC-10)', () => {
  afterEach(() => document.body.replaceChildren());

  it('CP-RNF070-243 anular se confirma en el panel: el foco va al motivo, es obligatorio, y al anular avisa a la lista (AP-219)', async () => {
    const { elemento, anulado, escribir, confirmar, http, fixture } = await abrir();
    expect(document.activeElement).toBe(elemento.querySelector('textarea'));
    expect(elemento.textContent).toContain('No se puede deshacer');
    expect(elemento.textContent).toContain('sus vales y sus liquidaciones quedan anulados');

    await confirmar();
    expect(elemento.textContent).toContain('Escriba el motivo: es obligatorio.');
    http.expectNone('/api/v1/archivos/5/anular');

    escribir('  Semana equivocada ');
    await confirmar();
    const peticion = http.expectOne('/api/v1/archivos/5/anular');
    expect(peticion.request.body).toEqual({ motivo: 'Semana equivocada' });
    expect(elemento.querySelector('button[type="submit"]')?.textContent?.trim()).toBe('Guardando…');
    peticion.flush({ ...ENTREGA, estado: 'ANULADO' });
    await new Promise((listo) => setTimeout(listo, 0));
    await fixture.whenStable();
    expect(anulado).toHaveBeenCalledTimes(1);
  });

  it('CP-RNF070-244 si anular falla, lo explica sin perder el motivo', async () => {
    const { elemento, anulado, escribir, confirmar, http, fixture } = await abrir();
    escribir('Semana equivocada');
    await confirmar();
    http.expectOne('/api/v1/archivos/5/anular').flush(
      { title: 'Conflicto', quePaso: 'Una corrida completada ya usó el archivo.' },
      { status: 409, statusText: 'Conflicto' },
    );
    await new Promise((listo) => setTimeout(listo, 0));
    await fixture.whenStable();
    expect(elemento.querySelector('conc-diagnostico')?.textContent).toContain('Una corrida completada ya usó el archivo.');
    expect((elemento.querySelector('textarea') as HTMLTextAreaElement).value).toBe('Semana equivocada');
    expect(anulado).not.toHaveBeenCalled();
  });

  it('CP-RNF070-245 Escape deja la confirmación y no llega al panel; con un motivo escrito, avisa en lugar de perderlo', async () => {
    const { elemento, cancelado, escribir, fixture } = await abrir();
    const alPanel = vi.fn();
    document.body.addEventListener('keydown', alPanel);
    const escape = () => elemento.querySelector('textarea')?.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    escribir('Semana');
    escape();
    await fixture.whenStable();
    expect(cancelado).not.toHaveBeenCalled();
    expect(elemento.textContent).toContain('Tiene un texto escrito. Si sale, se pierde.');
    escape();
    await fixture.whenStable();

    escribir('');
    escape();
    expect(cancelado).toHaveBeenCalledTimes(1);
    expect(alPanel).not.toHaveBeenCalled();
    document.body.removeEventListener('keydown', alPanel);
  });
});
