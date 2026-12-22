import { MatDialog } from '@angular/material/dialog';
import { abrirDialogo, configuracionDeDialogo } from './abrir-dialogo';

describe('abrirDialogo y su configuración (N-01, AP-472)', () => {
  it('CP-RNF070-183 cada tamaño con su ancho y el 90 % como máximo; el título enlazado y Esc atendido por la ventana', () => {
    const mediana = configuracionDeDialogo('mediano', { dato: 1 }, false);
    expect(mediana.width).toBe('40rem');
    expect(mediana.maxWidth).toBe('90vw');
    expect(mediana.maxHeight).toBe('calc(100dvh - 64px)');
    expect(mediana.ariaLabelledBy).toBe(`${mediana.id}-titulo`);
    // CP-RNF070-207: modal de verdad, como el panel encima (F17, AP-476); el CDK lo deja en falso por omisión
    expect(mediana.ariaModal).toBe(true);
    expect(configuracionDeDialogo('grande', undefined, true).ariaModal).toBe(true);
    expect(mediana.disableClose).toBe(true);
    expect(mediana.data).toEqual({ dato: 1 });
    expect(mediana.enterAnimationDuration).toBe('200ms');
    expect(configuracionDeDialogo('pequeno', undefined, false).width).toBe('32rem');
    expect(configuracionDeDialogo('grande', undefined, false).width).toBe('60rem');
    // Cada ventana con su id: dos títulos nunca comparten el suyo
    expect(configuracionDeDialogo('pequeno', undefined, false).id).not.toBe(mediana.id);
  });

  it('CP-RNF070-183 por debajo de 720 px, al ancho con 12 px de margen; la amplia, a pantalla entera', () => {
    const estrecha = configuracionDeDialogo('mediano', undefined, true);
    expect(estrecha.width).toBe('calc(100vw - 24px)');
    expect(estrecha.maxWidth).toBe('calc(100vw - 24px)');
    expect(estrecha.maxHeight).toBe('calc(100dvh - 64px)');
    const amplia = configuracionDeDialogo('grande', undefined, true);
    expect(amplia.width).toBe('100vw');
    expect(amplia.height).toBe('100dvh');
    expect(amplia.panelClass).toBe('dialogo-pantalla-entera');
  });

  it('CP-RNF070-184 nunca abre una ventana sobre otra: si ya hay una, responde como si se hubiera cancelado', async () => {
    const open = vi.fn();
    const dialogo = { open, openDialogs: [{}] } as unknown as MatDialog;
    await expect(abrirDialogo(dialogo, class {}, 'pequeno')).resolves.toBeUndefined();
    expect(open).not.toHaveBeenCalled();
  });
});
