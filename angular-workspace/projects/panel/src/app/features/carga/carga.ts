import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaHoraPipe } from '../../shared/formato/fecha-hora-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import {
  afterNextRender,
  Component,
  computed,
  DestroyRef,
  ElementRef,
  inject,
  Injector,
  OnInit,
  signal,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelect, MatSelectModule } from '@angular/material/select';
import { RouterLink } from '@angular/router';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { Icono } from '../../shared/icono/icono';
import { firstValueFrom, Subscription } from 'rxjs';
import { ArchivosRechazados } from '../../shared/archivos-rechazados/archivos-rechazados';
import { ArchivosApi, AvanceDeCarga, ResultadoDeCarga } from '../../core/api/archivos-api';
import { Avisos } from '../../core/avisos/avisos';
import { SalidaConfirmable } from '../../core/marco/salida-confirmable';
import { confirmar } from '../../shared/confirmacion/confirmacion';
import { AvanceDeLaCarga } from './avance-de-la-carga';
import { BancosApi } from '../../core/api/bancos-api';
import { ArchivoCargado, ArchivoNoProcesado, ArchivoRechazado, ArchivoRecibido, Banco, TipoDeArchivo } from '../../core/api/contrato';
import { EstadoLegible, estadoLegible } from '../../shared/estado/catalogo-de-estados';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { Alerta } from '../../shared/alerta/alerta';
import { formatearFechaHora } from '../../shared/formato/formatos';
import { conMiles } from '../../shared/paginacion/paginacion';
import { ImportesLegiblesPipe } from '../../shared/formato/importes-legibles-pipe';
import { MatTooltip } from '@angular/material/tooltip';

/** Una carga reciente, con su estado en palabras. */
interface CargaReciente {
  id: number;
  nombre: string;
  estado: EstadoLegible;
  recibidoAt: string;
}

const RECIENTES = 5;

/** El resultado de cada archivo de una carga de varios (AP-369). */
interface ResultadoDeVarios {
  nombre: string;
  resultado: ResultadoDeCarga;
}

/** Una carga que todavía no terminó: subiendo el archivo o esperando a que el servidor lo valide. */
type CargaEnCurso = Exclude<AvanceDeCarga, { fase: 'listo' }>;

/** Lo que se pide mientras el servidor valida; el reporte del ERP, que también se carga, es el que más tarda. */
const ESPERA = 'No cierre esta pantalla.';
const ESPERA_DEL_ERP = 'Con el reporte del ERP puede tardar más de un minuto. No cierre esta pantalla.';

/**
 * La carga manual de archivos (HU-003): se valida en la misma petición. Las liquidaciones se pueden subir varias a la
 * vez: forman un proceso de carga y van a un solo corte y una sola corrida (AP-369; DEC-069). Como en el prototipo del rediseño (AP-313): el
 * tipo, el liquidador o el banco y el archivo en tres pasos, y al lado las últimas cargas, de la lista de archivos
 * recibidos (OPA-007), sin un servicio nuevo.
 */
@Component({
  selector: 'conc-carga',
  imports: [
    MatTooltip,
    ImportesLegiblesPipe,
    Alerta,
    ArchivosRechazados,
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
    AvanceDeLaCarga,
  ],
  templateUrl: './carga.html',
  styles: `
    .carga {
      display: flex;
      flex-wrap: wrap;
      align-items: flex-start;
      gap: var(--conc-espacio-4);
      margin-bottom: var(--conc-espacio-6);
    }
    .seccion {
      margin: 0;
    }
    /* El formulario y su resultado a la izquierda; las cargas recientes a la derecha (UXS-03) */
    .columna-principal {
      flex: 999 1 560px;
      display: flex;
      flex-direction: column;
      gap: var(--conc-espacio-4);
      min-width: 0;
    }
    /* Sin resultado, la zona no deja hueco */
    .resultado-de-carga:empty {
      display: none;
    }
    .formulario-de-carga {
      display: flex;
      flex-direction: column;
      gap: var(--conc-espacio-6);
      padding: var(--conc-espacio-6);
    }
    .leyenda {
      display: flex;
      align-items: center;
      gap: var(--conc-espacio-2);
      margin: 0 0 var(--conc-espacio-2);
      padding: 0;
      font-size: var(--conc-tamano-ayuda);
      line-height: var(--conc-interlinea-ayuda);
      font-weight: var(--conc-peso-semi);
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
      font-size: var(--conc-tamano-leyenda);
      font-weight: var(--conc-peso-fuerte);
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
      gap: var(--conc-espacio-2);
    }
    .opcion {
      display: flex;
      align-items: flex-start;
      gap: var(--conc-espacio-3);
      padding: var(--conc-espacio-3) var(--conc-espacio-4);
      border: 1px solid var(--conc-borde-control);
      border-radius: var(--conc-radio-control);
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
      gap: var(--conc-espacio-1);
    }
    .campo-banco mat-form-field {
      width: 100%;
      max-width: 360px;
    }
    .zona {
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: var(--conc-espacio-2);
      padding: var(--conc-espacio-8) var(--conc-espacio-6);
      border: 2px dashed var(--conc-borde-zona);
      border-radius: var(--conc-radio-tarjeta);
      background: var(--conc-marca-tenue);
      text-align: center;
    }
    .zona.deshabilitada {
      opacity: 0.6;
    }
    .zona.encima {
      border-color: var(--conc-marca);
      background: var(--conc-marca-suave);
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
    .nombre,
    .arrastre {
      font-weight: var(--conc-peso-semi);
    }
    .elegido {
      display: flex;
      align-items: center;
      gap: var(--conc-espacio-3);
      margin-top: var(--conc-espacio-2);
      padding: var(--conc-espacio-1) var(--conc-espacio-1) var(--conc-espacio-1) var(--conc-espacio-3);
      border: 1px solid var(--conc-borde);
      border-radius: var(--conc-radio-control);
    }
    .nombre-archivo {
      flex: 1;
      min-width: 0;
      overflow-wrap: anywhere;
    }
    .zona p,
    .pie p {
      margin: 0;
    }
    .pie {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: flex-end;
      gap: var(--conc-espacio-2) var(--conc-espacio-3);
      padding-top: var(--conc-espacio-4);
      border-top: 1px solid var(--conc-separador);
    }
    .recientes {
      flex: 1 1 300px;
      display: flex;
      flex-direction: column;
      gap: var(--conc-espacio-3);
      padding: var(--conc-espacio-5);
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
      gap: var(--conc-espacio-2);
      padding: var(--conc-espacio-2) 0;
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
      font-size: var(--conc-tamano-leyenda);
      overflow-wrap: anywhere;
    }
    .dato-reciente .ayuda {
      font-size: var(--conc-tamano-leyenda);
      line-height: var(--conc-interlinea-leyenda);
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
    .lista-de-resultados {
      display: flex;
      flex-direction: column;
      gap: var(--conc-espacio-2);
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .lista-de-resultados li {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--conc-espacio-1) var(--conc-espacio-2);
    }
  `,
})
export class Carga implements OnInit, SalidaConfirmable {
  private readonly archivos = inject(ArchivosApi);
  private readonly bancosApi = inject(BancosApi);
  private readonly avisos = inject(Avisos);
  private readonly dialogo = inject(MatDialog);
  private readonly destruccion = inject(DestroyRef);
  private readonly inyector = inject(Injector);
  private readonly zonaDelResultado = viewChild.required<ElementRef<HTMLElement>>('zonaDelResultado');
  private readonly campoDelBanco = viewChild<MatSelect>('campoDelBanco');
  /** La petición de la carga en curso: anularla aborta la subida. */
  private envio: Subscription | null = null;

  protected readonly tipos: { valor: TipoDeArchivo; etiqueta: string; ayuda: string }[] = [
    { valor: 'LIQUIDACION', etiqueta: 'Liquidación', ayuda: 'Del liquidador, en ZIP o Excel' },
    { valor: 'PARTIDAS_ABIERTAS_ERP', etiqueta: 'Cuentas por cobrar', ayuda: 'Reporte del ERP' },
    { valor: 'ESTADO_CUENTA', etiqueta: 'Estado de cuenta', ayuda: 'Del banco receptor' },
  ];
  protected readonly tipo = new FormControl<TipoDeArchivo>('LIQUIDACION', { nonNullable: true });
  /** Empieza vacío: con uno ya elegido es fácil subir el archivo al que no es (F48 del cierre). */
  protected readonly banco = new FormControl<number | null>(null, Validators.required);
  /** El formulario reactivo: sin él, el envío sería el nativo del navegador y recargaría la página. */
  protected readonly formulario = new FormGroup({ tipo: this.tipo, banco: this.banco });
  protected readonly bancos = signal<Banco[]>([]);
  /** Los archivos elegidos: varios solo en una liquidación (AP-369). */
  protected readonly elegidos = signal<File[]>([]);
  /** En una carga de varios, cuál se está subiendo, desde 0. */
  protected readonly actual = signal(0);
  /** El resultado de cada archivo de una carga de varios; nulo en la de uno, que se muestra como siempre. */
  protected readonly resultados = signal<ResultadoDeVarios[] | null>(null);
  /** El proceso de la carga de varios en curso. */
  private proceso: string | null = null;
  protected readonly encima = signal(false);
  protected readonly cargado = signal<ArchivoCargado | null>(null);
  protected readonly noProcesado = signal<ArchivoNoProcesado | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);
  /** La carga en curso, con su avance (AP-320); nula si no hay ninguna. */
  protected readonly avance = signal<CargaEnCurso | null>(null);
  protected readonly cargando = computed(() => this.avance() !== null);
  /** La carga en curso mientras sube, con sus bytes; nula mientras valida. */
  protected readonly subida = computed(() => {
    const avance = this.avance();
    return avance?.fase === 'subiendo' ? avance : null;
  });
  protected readonly recientes = signal<CargaReciente[] | null>(null);
  protected readonly sinRecientes = signal(false);

  async ngOnInit(): Promise<void> {
    void this.leerRecientes();
    try {
      this.bancos.set(await firstValueFrom(this.bancosApi.todos()));
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  constructor() {
    this.tipo.valueChanges.subscribe((tipo) => {
      // Solo una liquidación admite varios: los demás tipos se cargan de a uno
      if (tipo !== 'LIQUIDACION' && this.elegidos().length > 1) {
        this.elegidos.set(this.elegidos().slice(0, 1));
      }
      // El elegido se conserva solo si sirve para el nuevo tipo
      if (!this.bancosDelTipo().some((banco) => banco.id === this.banco.value)) {
        this.banco.reset();
      }
    });
  }

  protected elegir(evento: Event): void {
    const entrada = evento.target as HTMLInputElement;
    this.elegidos.set(this.admitidos(entrada.files));
  }

  /** Si se pueden elegir varios: solo en una liquidación (AP-369). */
  protected admiteVarios(): boolean {
    return this.tipo.value === 'LIQUIDACION';
  }

  /** Durante una carga la zona no recibe archivos, pero sigue evitando que el navegador abra el que se suelte. */
  protected alArrastrar(evento: DragEvent): void {
    evento.preventDefault();
    this.encima.set(!this.cargando());
  }

  /** Los archivos soltados sobre la zona: varios en una liquidación; en los demás tipos, solo el primero. */
  protected alSoltar(evento: DragEvent): void {
    evento.preventDefault();
    this.encima.set(false);
    const soltados = this.admitidos(evento.dataTransfer?.files ?? null);
    if (soltados.length > 0 && !this.cargando()) {
      this.elegidos.set(soltados);
    }
  }

  /** Quita un archivo de los elegidos. */
  protected quitar(entrada: HTMLInputElement, indice: number): void {
    entrada.value = '';
    this.elegidos.set(this.elegidos().filter((_, otro) => otro !== indice));
  }

  private admitidos(lista: FileList | null): File[] {
    const todos = Array.from(lista ?? []);
    return this.admiteVarios() ? todos : todos.slice(0, 1);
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

  /** Lo que se pide mientras el servidor valida, según el tipo del archivo que se está cargando. */
  protected espera(): string {
    return this.tipo.value === 'PARTIDAS_ABIERTAS_ERP' ? ESPERA_DEL_ERP : ESPERA;
  }

  /**
   * Sube el archivo y sigue su avance (AP-320). Mientras dura, el formulario queda quieto; al terminar, el resultado
   * reemplaza a la barra, como antes.
   */
  protected cargar(): void {
    const elegidos = this.elegidos();
    // Lo que falta se dice todo a la vez: el liquidador, junto a su campo
    const sinBanco = this.necesitaBanco() && this.banco.value === null;
    if (sinBanco) {
      this.banco.markAsTouched();
      this.campoDelBanco()?.focus();
    }
    this.error.set(elegidos.length === 0 ? { quePaso: 'Elija un archivo.', porQue: null, queHacer: null, detalles: [] } : null);
    if (sinBanco || elegidos.length === 0) {
      return;
    }
    if (this.cargando()) {
      return;
    }
    this.error.set(null);
    this.cargado.set(null);
    this.noProcesado.set(null);
    // Varias liquidaciones a la vez forman un proceso de carga: un solo corte y una sola corrida (AP-369)
    const varios = elegidos.length > 1;
    this.proceso = varios ? crypto.randomUUID() : null;
    this.resultados.set(varios ? [] : null);
    this.formulario.disable({ emitEvent: false });
    this.subir(0);
  }

  /** Sube el archivo de esa posición; al terminar, el siguiente, de uno en uno y en el orden elegido. */
  private subir(indice: number): void {
    const archivo = this.elegidos()[indice];
    const bancoId = this.necesitaBanco() ? this.banco.value : null;
    this.actual.set(indice);
    this.avance.set({ fase: 'subiendo', cargados: 0, total: archivo.size || null });
    this.envio = this.archivos
      .cargarConAvance(archivo, this.tipo.value, bancoId, this.proceso)
      .pipe(takeUntilDestroyed(this.destruccion))
      .subscribe({
        next: (avance) => (avance.fase === 'listo' ? this.alTerminar(indice, avance.resultado) : this.avance.set(avance)),
        error: (error: unknown) => {
          this.error.set(diagnosticoDe(error));
          this.terminar();
          if (this.resultados() !== null) {
            void this.leerRecientes();
          }
        },
      });
  }

  private alTerminar(indice: number, resultado: ResultadoDeCarga): void {
    const resultados = this.resultados();
    if (resultados === null) {
      this.mostrar(resultado);
      return;
    }
    const elegidos = this.elegidos();
    this.resultados.set([...resultados, { nombre: elegidos[indice].name, resultado }]);
    if (indice + 1 < elegidos.length) {
      this.subir(indice + 1);
      return;
    }
    this.terminar();
    void this.leerRecientes();
  }

  /** Cuántos archivos tiene la carga y cuál va, para la barra de una carga de varios. */
  protected nombreEnCurso(): string {
    const elegidos = this.elegidos();
    const archivo = elegidos[this.actual()];
    if (!archivo) {
      return '';
    }
    return elegidos.length > 1 ? `${archivo.name} (${this.actual() + 1} de ${elegidos.length})` : archivo.name;
  }

  /** El resultado de un archivo de una carga de varios, en palabras. */
  protected resumen(resultado: ResultadoDeCarga): string {
    switch (resultado.estado) {
      case 'DUPLICADO':
        return `Repetido: ya se había recibido el ${formatearFechaHora((resultado as ArchivoNoProcesado).cargadoAt)}`;
      case 'RECHAZADO':
        return `Rechazado: ${(resultado as ArchivoNoProcesado).porQue}`;
      default: {
        const cuantos = this.rechazadosDe(resultado).length;
        return cuantos === 0 ? 'Recibido y validado' : `Recibido, pero ${this.cuantosRechazados(cuantos)}`;
      }
    }
  }

  protected readonly conMiles = conMiles;

  /** Lo único que se anuncia del resultado: su resumen, no toda la zona (UXA-14). */
  protected readonly anuncio = computed(() => {
    if (this.cargando()) {
      return '';
    }
    const varios = this.resultados();
    if (varios && varios.length > 0) {
      const rechazados = this.rechazadosDeVarios().length;
      return `Proceso de carga de ${varios.length} archivos terminado${rechazados > 0 ? `: ${this.cuantosRechazados(rechazados)}` : ''}.`;
    }
    const cargado = this.cargado();
    if (cargado) {
      const rechazados = this.rechazadosDe(cargado).length;
      return rechazados > 0 ? `Entrega recibida, pero ${this.cuantosRechazados(rechazados)}.` : 'Archivo recibido y validado.';
    }
    const noProcesado = this.noProcesado();
    if (noProcesado) {
      return noProcesado.estado === 'DUPLICADO' ? 'Archivo repetido: no se procesa otra vez.' : `Archivo rechazado: ${noProcesado.quePaso ?? ''}`;
    }
    return '';
  });

  /** Los archivos de un ZIP que no se aceptaron, aunque la entrega sea válida (AP-407). */
  protected rechazadosDe(resultado: ResultadoDeCarga): ArchivoRechazado[] {
    return resultado.rechazados ?? [];
  }

  /** Los de todas las entregas de una carga de varios. */
  protected readonly rechazadosDeVarios = computed(() =>
    (this.resultados() ?? []).flatMap((uno) => this.rechazadosDe(uno.resultado)),
  );

  protected cuantosRechazados(cuantos: number): string {
    return cuantos === 1 ? '1 de sus archivos se rechazó' : `${cuantos} de sus archivos se rechazaron`;
  }

  /** Si algún archivo de la carga de varios quedó en el proceso. */
  protected algunoValidado(): boolean {
    return (this.resultados() ?? []).some(
      (uno) => uno.resultado.estado !== 'DUPLICADO' && uno.resultado.estado !== 'RECHAZADO',
    );
  }

  /**
   * Solo mientras sube: anular la petición aborta la subida y el servidor no recibe el archivo. Mientras valida ya no
   * se puede, porque el servidor lo recibió y sigue aunque el navegador deje de esperar.
   */
  protected cancelar(): void {
    if (this.avance()?.fase !== 'subiendo') {
      return;
    }
    this.envio?.unsubscribe();
    const ya = this.resultados()?.length ?? 0;
    this.terminar();
    this.avisos.exito(
      ya > 0
        ? `Carga cancelada: los ${ya} archivos ya cargados quedan; los demás no se procesaron.`
        : 'Carga cancelada: el archivo no se procesó.',
    );
  }

  /** Con una carga a medias, pregunta antes de dejar la pantalla, con lo que pasará en cada fase. */
  async puedeSalir(): Promise<boolean> {
    const avance = this.avance();
    if (avance === null) {
      return true;
    }
    const respuesta = await confirmar(
      this.dialogo,
      avance.fase === 'subiendo'
        ? {
            titulo: '¿Salir y cancelar la carga?',
            consecuencia: 'El archivo todavía se está subiendo: si sale, la carga se cancela y el archivo no se procesa.',
            accion: 'Salir y cancelar',
            destructiva: true,
          }
        : {
            titulo: '¿Salir mientras se valida el archivo?',
            consecuencia:
              'El servidor ya recibió el archivo y seguirá con él aunque salga. El resultado quedará en «Archivos recibidos».',
            accion: 'Salir',
          },
    );
    return respuesta;
  }

  private mostrar(resultado: ResultadoDeCarga): void {
    if (resultado.estado === 'DUPLICADO' || resultado.estado === 'RECHAZADO') {
      this.noProcesado.set(resultado as ArchivoNoProcesado);
    } else {
      this.cargado.set(resultado as ArchivoCargado);
    }
    this.terminar();
    void this.leerRecientes();
  }

  private terminar(): void {
    this.envio = null;
    this.avance.set(null);
    this.formulario.enable({ emitEvent: false });
    if (this.hayRechazos()) {
      this.mostrarElResultado();
    }
  }

  /** Si la carga dejó algo fuera: el archivo entero, o alguno de los de una entrega. */
  private hayRechazos(): boolean {
    const unicos = [this.cargado(), this.noProcesado()].filter((uno) => uno !== null);
    return [...unicos, ...(this.resultados() ?? []).map((uno) => uno.resultado)].some(
      (resultado) => resultado.estado === 'RECHAZADO' || this.rechazadosDe(resultado).length > 0,
    );
  }

  /** El resultado sale debajo del formulario, fuera de la vista en una pantalla normal: un rechazo se lleva a la vista. */
  private mostrarElResultado(): void {
    afterNextRender(() => this.zonaDelResultado().nativeElement.scrollIntoView?.({ block: 'start' }), {
      injector: this.inyector,
    });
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
