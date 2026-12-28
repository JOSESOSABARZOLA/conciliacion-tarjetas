import { ChangeDetectionStrategy, Component, computed, inject, input, output, viewChild } from '@angular/core';
import { ArchivosApi } from '../../core/api/archivos-api';
import { conDiagnostico } from '../../core/http/con-diagnostico';
import { FormularioDelPaso } from '../../shared/paso-de-decision/paso-de-decision';
import { DatosDelPasoConMotivo, PasoConMotivo } from '../../shared/paso-con-motivo/paso-con-motivo';
import { DatosDelDetalle } from './detalle-de-archivo';

/** Lo que pasa al anular un archivo de ese tipo: los mismos textos y la misma regla de siempre (AP-321; Q-65). */
export function consecuenciaDeAnular(tipo: string): string {
  return (
    `Un archivo anulado ya no se usa para nada: ${efectoDeAnular(tipo)} No se puede deshacer, pero el mismo archivo ` +
    'se puede volver a subir. No se puede anular lo que ya usó una corrida completada ni un estado de cuenta con un ' +
    'cruce bancario confirmado. Regla provisional hasta que VERIS defina quién anula.'
  );
}

/**
 * UXM-21: anular el archivo se confirma dentro de su panel lateral, sin abrir otra ventana (DESIGN.md, Ventanas), con el
 * paso común: pide el motivo, avisa antes de perderlo y explica dentro lo que falle (N12).
 */
@Component({
  selector: 'conc-anular-archivo',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [PasoConMotivo],
  template: `<conc-paso-con-motivo [datos]="paso()" (cancelar)="cancelar.emit()" (decidido)="anulado.emit()" />`,
})
export class AnularArchivo implements FormularioDelPaso {
  readonly datos = input.required<DatosDelDetalle>();
  /** Se deja sin anular: el panel vuelve a sus acciones. */
  readonly cancelar = output<void>();
  /** Se anuló: la lista cierra el panel y vuelve a leerse. */
  readonly anulado = output<void>();

  private readonly archivos = inject(ArchivosApi);
  private readonly formulario = viewChild.required(PasoConMotivo);
  protected readonly paso = computed<DatosDelPasoConMotivo>(() => {
    const { archivo } = this.datos();
    return {
      titulo: 'Anular el archivo',
      consecuencia: consecuenciaDeAnular(archivo.tipo),
      accion: 'Anular',
      destructiva: true,
      irreversible: true,
      etiqueta: 'Motivo de la anulación',
      guardar: async (motivo) => {
        await conDiagnostico(this.archivos.anular(archivo.id, motivo));
        return `${archivo.nombreOriginal} anulado.`;
      },
    };
  });

  pedirSalida(salir: () => void, siSeQueda?: () => void): void {
    this.formulario().pedirSalida(salir, siSeQueda);
  }

  perderiaTexto(): boolean {
    return this.formulario().perderiaTexto();
  }
}


function efectoDeAnular(tipo: string): string {
  switch (tipo) {
    case 'LIQUIDACION':
      return (
        'sus vales y sus liquidaciones quedan anulados y sus errores, descartados; si es una entrega, también' +
        ' sus Excel.'
      );
    case 'PARTIDAS_ABIERTAS_ERP':
      return (
        'sus cuentas por cobrar dejan de estar vigentes y, si es el último reporte del ERP, no se podrá' +
        ' conciliar hasta cargar otro.'
      );
    case 'ESTADO_CUENTA':
      return 'sus movimientos quedan anulados y sus cruces bancarios propuestos, rechazados.';
    default:
      return '';
  }
}
