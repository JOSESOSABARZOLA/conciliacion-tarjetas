import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { RouterLink } from '@angular/router';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { Icono } from '../../shared/icono/icono';
import { firstValueFrom } from 'rxjs';
import { ArchivosApi } from '../../core/api/archivos-api';
import { BancosApi } from '../../core/api/bancos-api';
import { ArchivoCargado, ArchivoNoProcesado, ArchivoRecibido, Banco, TipoDeArchivo } from '../../core/api/contrato';
import { EstadoLegible, estadoLegible } from '../../shared/estado/catalogo-de-estados';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';

/** Una carga reciente, con su estado en palabras. */
interface CargaReciente {
  id: number;
  nombre: string;
  estado: EstadoLegible;
  recibidoAt: string;
}

const RECIENTES = 5;

/**
 * La carga manual de archivos (HU-003): se valida en la misma petición. Como en el prototipo del rediseño (AP-313): el
 * tipo, el liquidador o el banco y el archivo en tres pasos, y al lado las últimas cargas, de la lista de archivos
 * recibidos (OPA-007), sin un servicio nuevo.
 */
@Component({
  selector: 'conc-carga',
  imports: [
    TarjetaDeDiagnostico,
    EtiquetaDeEstado,
    FechaHoraPipe,
    ImportePipe,
    ReactiveFormsModule,
    MatFormFieldModule,
    MatSelectModule,
    MatButtonModule,
    RouterLink,
    Encabezado,
    Icono,
  ],
  templateUrl: './carga.html',
  styles: `
    .carga {
      display: flex;
      flex-wrap: wrap;
      align-items: flex-start;
      gap: 16px;
      margin-bottom: 24px;
    }
    .seccion {
      margin: 0;
    }
    .formulario-de-carga {
      flex: 999 1 560px;
      display: flex;
      flex-direction: column;
      gap: 24px;
      padding: 24px;
    }
    .leyenda {
      display: flex;
      align-items: center;
      gap: 10px;
      margin: 0 0 10px;
      padding: 0;
      font-size: 13px;
      line-height: 18px;
      font-weight: 600;
      color: var(--conc-texto);
    }
    .paso {
      display: inline-grid;
      flex: none;
      place-items: center;
      width: 24px;
      height: 24px;
      border-radius: 50%;
      background: var(--conc-marca-suave);
      color: var(--conc-marca-intenso);
      font-size: 12px;
      font-weight: 700;
    }
    .tipos {
      margin: 0;
      padding: 0;
      border: 0;
      min-width: 0;
    }
    .opciones {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
      gap: 10px;
    }
    .opcion {
      display: flex;
      align-items: flex-start;
      gap: 12px;
      padding: 14px 16px;
      border: 1px solid var(--conc-borde-control);
      border-radius: 10px;
      background: var(--conc-superficie);
      cursor: pointer;
    }
    .opcion:hover {
      border-color: var(--conc-marca);
    }
    .opcion.elegida {
      border-color: var(--conc-marca);
      background: var(--conc-marca-tenue);
      box-shadow: inset 0 0 0 1px var(--conc-marca);
    }
    .opcion input {
      flex: none;
      width: 18px;
      height: 18px;
      margin: 1px 0 0;
      accent-color: var(--conc-marca);
    }
    .texto-de-opcion {
      display: flex;
      flex-direction: column;
      gap: 2px;
    }
    .nombre {
      font-weight: 600;
    }
    .campo-banco mat-form-field {
      width: 100%;
      max-width: 360px;
    }
    .zona {
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 10px;
      padding: 32px 24px;
      border: 2px dashed var(--conc-borde-zona);
      border-radius: var(--conc-radio-tarjeta);
      background: var(--conc-marca-tenue);
      text-align: center;
    }
    .zona.encima {
      border-color: var(--conc-marca);
      background: var(--conc-marca-suave);
    }
    .zona p {
      margin: 0;
    }
    .icono-zona {
      display: grid;
      place-items: center;
      width: 48px;
      height: 48px;
      border-radius: var(--conc-radio-tarjeta);
      background: var(--conc-marca-suave);
      color: var(--conc-marca);
    }
    .arrastre {
      font-weight: 600;
    }
    .elegido {
      display: flex;
      align-items: center;
      gap: 12px;
      margin-top: 10px;
      padding: 4px 4px 4px 14px;
      border: 1px solid var(--conc-borde);
      border-radius: var(--conc-radio-control);
    }
    .nombre-archivo {
      flex: 1;
      min-width: 0;
      overflow-wrap: anywhere;
    }
    .pie {
      display: flex;
      justify-content: flex-end;
      padding-top: 16px;
      border-top: 1px solid var(--conc-separador);
    }
    .recientes {
      flex: 1 1 300px;
      display: flex;
      flex-direction: column;
      gap: 12px;
      padding: 20px;
    }
    .recientes .titulo-seccion {
      margin: 0;
    }
    .recientes ul {
      display: flex;
      flex-direction: column;
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .recientes li {
      display: flex;
      gap: 10px;
      padding: 10px 0;
      border-top: 1px solid var(--conc-separador);
    }
    .recientes li conc-icono {
      flex: none;
    }
    .dato-reciente {
      min-width: 0;
    }
    .dato-reciente p {
      margin: 0;
    }
    .dato-reciente .mono {
      font-size: 12px;
      overflow-wrap: anywhere;
    }
    .dato-reciente .ayuda {
      font-size: 12px;
      line-height: 16px;
    }
    .rol--exito {
      color: var(--conc-barra-exito);
    }
    .rol--advertencia {
      color: var(--conc-barra-advertencia);
    }
    .rol--peligro {
      color: var(--conc-barra-peligro);
    }
    .rol--informacion {
      color: var(--conc-barra-informacion);
    }
    .rol--neutro {
      color: var(--conc-barra-neutro);
    }
    .ver-todos {
      align-self: flex-start;
    }
    .resultado {
      display: flex;
      flex-direction: column;
      align-items: flex-start;
      gap: 12px;
      max-width: 560px;
      margin-bottom: 16px;
    }
    .resultado p {
      margin: 0;
    }
    .resultado--exito {
      border-color: var(--conc-barra-exito);
      box-shadow: inset 0 3px 0 var(--conc-barra-exito);
    }
    .resultado--advertencia {
      border-color: var(--conc-barra-advertencia);
      box-shadow: inset 0 3px 0 var(--conc-barra-advertencia);
    }
    .resultado--peligro {
      border-color: var(--conc-barra-peligro);
      box-shadow: inset 0 3px 0 var(--conc-barra-peligro);
    }
  `,
})
export class Carga implements OnInit {
  private readonly archivos = inject(ArchivosApi);
  private readonly bancosApi = inject(BancosApi);

  protected readonly tipos: { valor: TipoDeArchivo; etiqueta: string; ayuda: string }[] = [
    { valor: 'LIQUIDACION', etiqueta: 'Liquidación', ayuda: 'Del liquidador, en ZIP o Excel' },
    { valor: 'PARTIDAS_ABIERTAS_ERP', etiqueta: 'Cuentas por cobrar', ayuda: 'Reporte del ERP' },
    { valor: 'ESTADO_CUENTA', etiqueta: 'Estado de cuenta', ayuda: 'Del banco receptor' },
  ];
  protected readonly tipo = new FormControl<TipoDeArchivo>('LIQUIDACION', { nonNullable: true });
  protected readonly banco = new FormControl<number | null>(null);
  /** El formulario reactivo: sin él, el envío sería el nativo del navegador y recargaría la página. */
  protected readonly formulario = new FormGroup({ tipo: this.tipo, banco: this.banco });
  protected readonly bancos = signal<Banco[]>([]);
  protected readonly archivo = signal<File | null>(null);
  protected readonly encima = signal(false);
  protected readonly cargado = signal<ArchivoCargado | null>(null);
  protected readonly noProcesado = signal<ArchivoNoProcesado | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly enviando = signal(false);
  protected readonly recientes = signal<CargaReciente[] | null>(null);
  protected readonly sinRecientes = signal(false);

  async ngOnInit(): Promise<void> {
    void this.leerRecientes();
    try {
      const bancos = await firstValueFrom(this.bancosApi.todos());
      this.bancos.set(bancos);
      this.banco.setValue(bancos.find((banco) => banco.codigo === 'diners')?.id ?? bancos[0]?.id ?? null);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  constructor() {
    this.tipo.valueChanges.subscribe((tipo) => {
      const opciones = this.bancosDelTipo();
      if (!opciones.some((banco) => banco.id === this.banco.value)) {
        const preferido = tipo === 'ESTADO_CUENTA' ? 'pichincha' : 'diners';
        this.banco.setValue(opciones.find((banco) => banco.codigo === preferido)?.id ?? opciones[0]?.id ?? null);
      }
    });
  }

  protected elegir(evento: Event): void {
    const entrada = evento.target as HTMLInputElement;
    this.archivo.set(entrada.files?.item(0) ?? null);
  }

  protected alArrastrar(evento: DragEvent): void {
    evento.preventDefault();
    this.encima.set(true);
  }

  /** Un archivo soltado sobre la zona; si se sueltan varios, solo el primero: una carga es un archivo. */
  protected alSoltar(evento: DragEvent): void {
    evento.preventDefault();
    this.encima.set(false);
    const soltado = evento.dataTransfer?.files.item(0) ?? null;
    if (soltado) {
      this.archivo.set(soltado);
    }
  }

  protected quitar(entrada: HTMLInputElement): void {
    entrada.value = '';
    this.archivo.set(null);
  }

  protected necesitaBanco(): boolean {
    return this.tipo.value !== 'PARTIDAS_ABIERTAS_ERP';
  }

  protected nombreDelBanco(): string {
    return this.tipo.value === 'ESTADO_CUENTA' ? 'Banco receptor' : 'Liquidador';
  }

  /** El número del paso del archivo: el reporte del ERP no lleva liquidador, y el archivo pasa a ser el segundo. */
  protected pasoDelArchivo(): number {
    return this.necesitaBanco() ? 3 : 2;
  }

  /** El estado de cuenta llega con su banco receptor (AP-226); la liquidación, con su liquidador. */
  protected bancosDelTipo(): Banco[] {
    return this.tipo.value === 'ESTADO_CUENTA'
      ? this.bancos().filter((banco) => banco.esReceptor)
      : this.bancos().filter((banco) => banco.esAdquirente);
  }

  protected async cargar(): Promise<void> {
    const archivo = this.archivo();
    if (!archivo) {
      this.error.set({ quePaso: 'Elija un archivo.', porQue: null, queHacer: null, detalles: [] });
      return;
    }
    this.enviando.set(true);
    this.error.set(null);
    this.cargado.set(null);
    this.noProcesado.set(null);
    try {
      const resultado = await firstValueFrom(
        this.archivos.cargar(archivo, this.tipo.value, this.necesitaBanco() ? this.banco.value : null),
      );
      if (resultado.estado === 'DUPLICADO' || resultado.estado === 'RECHAZADO') {
        this.noProcesado.set(resultado as ArchivoNoProcesado);
      } else {
        this.cargado.set(resultado as ArchivoCargado);
      }
      void this.leerRecientes();
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.enviando.set(false);
    }
  }

  /** Las últimas cargas; si no se pueden leer, se dice en su tarjeta y la carga sigue disponible. */
  private async leerRecientes(): Promise<void> {
    try {
      const pagina = await firstValueFrom(this.archivos.lista({ bancoId: null, tipo: null, estado: null }, 0, RECIENTES));
      this.recientes.set(pagina.content.map(cargaReciente));
      this.sinRecientes.set(false);
    } catch {
      this.sinRecientes.set(true);
    }
  }
}

function cargaReciente(archivo: ArchivoRecibido): CargaReciente {
  return {
    id: archivo.id,
    nombre: archivo.nombreOriginal,
    estado: estadoLegible('archivo', archivo.estado),
    recibidoAt: archivo.recibidoAt,
  };
}
