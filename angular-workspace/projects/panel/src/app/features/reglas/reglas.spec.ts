import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { ReglasDelLiquidador, VersionDeReglas } from '../../core/api/contrato';
import { Reglas } from './reglas';

const VIGENTE: VersionDeReglas = {
  id: 12,
  ambito: 'LIQUIDADOR',
  bancoId: 1,
  packVersion: '0.9.0',
  gitCommit: 'abc1234',
  desplegadoAt: '2026-12-01T10:00:00Z',
  vigente: true,
};
const ANTERIOR: VersionDeReglas = { ...VIGENTE, id: 9, packVersion: '0.8.0', vigente: false };

async function estable(fixture: { whenStable(): Promise<unknown>; detectChanges(): void }) {
  await fixture.whenStable();
  await fixture.whenStable();
  fixture.detectChanges();
}

describe('Reglas', () => {
  it('CP-060-01-6 abre la versión vigente del liquidador por archivo del pack y muestra las diferencias con otra', async () => {
    await TestBed.configureTestingModule({
      imports: [Reglas],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    const fixture = TestBed.createComponent(Reglas);
    fixture.componentRef.setInput('bancoId', '1');
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/v1/bancos').flush([
      { id: 1, codigo: 'diners', nombre: 'Diners Club', esAdquirente: true, esReceptor: false, marcas: [] },
    ]);
    http.expectOne('/api/v1/bank-packs?bancoId=1').flush([VIGENTE, ANTERIOR]);
    await estable(fixture);
    const reglas: ReglasDelLiquidador = {
      ...VIGENTE,
      config: { ambito: 'LIQUIDADOR', archivos: { 'bank.yaml': { pack_version: '0.9.0' }, 'layouts/sftp.yaml': {} } },
      parametrosEfectivos: [
        { clave: 'perfiles_excluidos', valor: ['clientes generales'], fuente: 'VERIS: RB-12', origen: 'PACK', versionId: null },
      ],
    };
    http.expectOne('/api/v1/bank-packs/12').flush(reglas);
    await estable(fixture);
    const elemento = fixture.nativeElement as HTMLElement;

    expect(elemento.textContent).toContain('Versión 0.9.0 · vigente');
    expect(elemento.textContent).toContain('perfiles_excluidos');
    // El valor en una lista y el commit abreviado con su botón para copiarlo, sin JSON (iteración 2, 1.14)
    const valor = elemento.querySelector('tbody conc-valor-legible li');
    expect(valor?.textContent?.trim()).toBe('clientes generales');
    expect(elemento.querySelector('tbody')?.textContent).not.toContain('["');
    expect(elemento.querySelector('.datos conc-copiable button')?.getAttribute('aria-label')).toBe(
      'Copiar el commit completo',
    );
    const secciones = Array.from(elemento.querySelectorAll('summary')).map((s) => s.textContent?.trim());
    expect(secciones).toEqual(['Liquidador, calendario y plazos (bank.yaml)', 'Formato del archivo: sftp (layouts/sftp.yaml)']);

    const comparar = Array.from(elemento.querySelectorAll('button')).find(
      (b) => b.textContent?.trim() === 'Ver diferencias',
    );
    comparar?.click();
    http.expectOne('/api/v1/bank-packs/12/diff?contra=9').flush([
      { archivo: 'bank.yaml', ruta: '/pack_version', cambio: 'CAMBIADO', antes: '0.8.0', despues: '0.9.0' },
    ]);
    await estable(fixture);

    expect(elemento.textContent).toContain('Diferencias de 0.8.0 a 0.9.0');
    expect(elemento.textContent).toContain('/pack_version');
    // El cambio en palabras, no el código del servidor (UXS-16)
    expect(elemento.querySelector('[aria-labelledby="titulo-diferencias"] tbody')?.textContent).toContain('Cambiado');
    expect(elemento.querySelector('[aria-labelledby="titulo-diferencias"] tbody')?.textContent).not.toContain('CAMBIADO');
  });

  it('CP-RNF070-138 abre la versión y la comparación que pide la dirección (UXD-24)', async () => {
    await TestBed.configureTestingModule({
      imports: [Reglas],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { queryParamMap: convertToParamMap({ version: '9', contra: '12' }) } },
        },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(Reglas);
    fixture.componentRef.setInput('bancoId', '1');
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/v1/bancos').flush([]);
    http.expectOne('/api/v1/bank-packs?bancoId=1').flush([VIGENTE, ANTERIOR]);
    await estable(fixture);
    http.expectOne('/api/v1/bank-packs/9').flush({
      ...ANTERIOR,
      config: { ambito: 'LIQUIDADOR', archivos: {} },
      parametrosEfectivos: [],
    } satisfies ReglasDelLiquidador);
    await estable(fixture);
    http.expectOne('/api/v1/bank-packs/9/diff?contra=12').flush([
      { archivo: 'matching.yaml', ruta: '/llaves', cambio: 'AGREGADO', antes: null, despues: ['voucher'] },
    ]);
    await estable(fixture);

    const elemento = fixture.nativeElement as HTMLElement;
    expect(elemento.textContent).toContain('Versión 0.8.0');
    expect(elemento.textContent).toContain('Diferencias de 0.9.0 a 0.8.0');
    expect(elemento.textContent).toContain('Añadido');
  });
});

