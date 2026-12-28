import { AccionDeFila, AccionesDeFila } from '../../shared/acciones-de-fila/acciones-de-fila';
import { EstadoVacio } from '../../shared/estado-vacio/estado-vacio';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { afterNextRender, Component, computed, effect, ElementRef, inject, Injector, input, OnInit, signal, untracked } from '@angular/core';
import { FormControl } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { ChipsDeFiltro, OpcionDeFiltro } from '../../shared/chips-de-filtro/chips-de-filtro';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { Icono } from '../../shared/icono/icono';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { BancosApi } from '../../core/api/bancos-api';
import { Banco, Corrida, CorteDeBanco, Progreso } from '../../core/api/contrato';
import { CortesApi } from '../../core/api/cortes-api';
import { CorridasApi } from '../../core/api/corridas-api';
import { diagnosticoDe } from '../../core/http/problema';
import { pantallaDeUnCorte } from '../../core/marco/navegacion';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { ResultadoDeCorrida } from './resultado-de-corrida';
import { ProgresoService, Seguimiento } from '../../core/progreso/progreso';
import { Alerta } from '../../shared/alerta/alerta';
import { enColaEnPalabras } from '../../shared/formato/cola';
import { AVISO_SIN_FECHAS_DE_LOS_VALES, fechasDeLosVales } from '../../shared/formato/formatos';
import { ImportesLegiblesPipe } from '../../shared/formato/importes-legibles-pipe';
import { Proceso } from '../../shared/proceso/proceso';

const VERBOS: Record<string, string> = {
  PREPARACION: 'Preparando',
  CONCILIACION: 'Conciliando',
  REPROCESO_ERRORES: 'Reprocesando los errores de',
};

/**
 * Los cortes de un banco, preparar los que tienen archivos validados y ver el avance y el resultado de su corrida
 * (HU-019, HU-024, HU-026). La conciliación con AX se lanza desde el corte, donde se ven sus tres etapas (AP-293).
 */
@Component({
  selector: 'conc-corridas',
  imports: [
    Proceso,
    ImportesLegiblesPipe,
    Alerta,
    TarjetaDeDiagnostico,
    AccionesDeFila,
    EstadoVacio,
    EtiquetaDeEstado,
    MatButtonModule,
    ResultadoDeCorrida,
    ChipsDeFiltro,
    Encabezado,
    Icono,
    RouterLink,
  ],
  templateUrl: './corridas.html',
  styles: `
    @use 'puntos-de-corte' as pc;

    conc-chips-de-filtro {
      display: block;
      margin-bottom: var(--conc-espacio-4);
    }
    .cabecera-cortes {
      display: flex;
      flex-wrap: wrap;
      align-items: baseline;
      justify-content: space-between;
      gap: var(--conc-espacio-1) var(--conc-espacio-4);
    }
    .subtitulo {
      margin: 0;
      font-size: var(--conc-tamano-ayuda);
      line-height: var(--conc-interlinea-ayuda);
    }
    .periodo {
      font-weight: var(--conc-peso-dato);
    }
    .sin-fechas {
      display: block;
    }
    .en-curso {
      display: flex;
      flex-direction: column;
      gap: var(--conc-espacio-3);
      padding: var(--conc-espacio-4) var(--conc-espacio-5);
    }
    .cabecera-en-curso {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--conc-espacio-2) var(--conc-espacio-3);
    }
    .cabecera-en-curso .numero-de-corrida {
      margin: 0;
    }
    .cabecera-en-curso .titulo-seccion {
      font-size: var(--conc-tamano-cuerpo);
      line-height: var(--conc-interlinea-cuerpo);
    }
    .numero-de-corrida {
      margin-left: var(--conc-espacio-2);
      font-size: var(--conc-tamano-ayuda);
      line-height: var(--conc-interlinea-ayuda);
    }
    .ultima-corrida {
      display: inline-flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--conc-espacio-1) var(--conc-espacio-2);
      font-size: var(--conc-tamano-ayuda);
      line-height: var(--conc-interlinea-ayuda);
    }
    .avance {
      margin: 0;
      font-size: var(--conc-tamano-ayuda);
      line-height: var(--conc-interlinea-ayuda);
    }
    .sin-conexion {
      margin: 0;
      color: var(--conc-peligro);
    }
    conc-alerta {
      display: block;
      margin-bottom: var(--conc-espacio-4);
    }
    .motivo {
      font-size: var(--conc-tamano-ayuda);
      line-height: var(--conc-interlinea-ayuda);
      color: var(--conc-texto-secundario);
    }
    /* Los botones no tocan los bordes de su fila */
    .tabla.tabla--financiera tbody td {
      padding-block: var(--conc-espacio-2);
    }
    /* Bajo su cifra, en una columna estrecha: no ensancha la tabla */
    .motivo-de-la-fila {
      display: block;
      min-width: 9rem;
      white-space: normal;
    }
    /* El mismo ancho en todas las filas: el menú de las demás acciones queda siempre en el mismo lugar (M12) */
    .accion-de-la-fila {
      min-width: 8.5rem;
    }
    /* En el teléfono, el botón y su menú caben enteros junto al periodo, que queda fijo */
    @include pc.hasta(pc.$medio) {
      .accion-de-la-fila {
        min-width: 8rem;
      }
    }
    .nota {
      display: flex;
      align-items: flex-start;
      gap: var(--conc-espacio-2);
      margin: 0 0 var(--conc-espacio-4);
      padding: var(--conc-espacio-2) var(--conc-espacio-3);
      border-radius: var(--conc-radio-control);
      background: var(--conc-informacion-contenedor);
      color: var(--conc-informacion);
    }
    .nota conc-icono {
      margin-top: 1px;
    }
    .nota a {
      color: inherit;
      font-weight: var(--conc-peso-dato);
    }
  `,
})
export class Corridas implements OnInit {
  private readonly bancosApi = inject(BancosApi);
  private readonly cortesApi = inject(CortesApi);
  private readonly corridasApi = inject(CorridasApi);
  private readonly sesion = inject(Sesion);
  private readonly router = inject(Router);
  /** El avance lo consulta un solo servicio (UX-04 UXT-08): salir y volver retoma el mismo seguimiento. */
  private readonly progresoService = inject(ProgresoService);
  private readonly elemento = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly inyector = inject(Injector);
  private readonly seguimiento = signal<{ corridaId: number; tipo: string; datos: Seguimiento } | null>(null);

  /** La pantalla de un corte que se pidió en el menú sin corte: el parámetro `para` de la dirección (AP-319). */
  readonly para = input<string | undefined>();
  /** Esa pantalla, si la clave es una de ellas: se avisa de que falta el corte, y el corte que se elija la abre. */
  protected readonly pantallaPedida = computed(() => pantallaDeUnCorte(this.para()));
  /** Si ya llegaron los cortes del liquidador: hasta entonces no se puede decir si hay alguno. */
  protected readonly cortesCargados = signal(false);
  protected readonly banco = new FormControl<number | null>(null);
  protected readonly bancos = signal<Banco[]>([]);
  protected readonly cortes = signal<CorteDeBanco[]>([]);
  protected readonly corrida = signal<Corrida | null>(null);
  /** El corte de la corrida que se ve: el de la fila desde la que se preparó o se pidió su resultado. */
  protected readonly corteDeLaCorrida = signal<CorteDeBanco | null>(null);
  /** Si la persona pidió el resultado: se abre desplegado. Al terminar una corrida sola, queda plegado (M13). */
  protected readonly resultadoPedido = signal(false);
  protected readonly error = signal<Diagnostico | null>(null);
  /** La corrida que se sigue mientras está en ejecución, con su avance del servidor. */
  protected readonly enCurso = computed(() => {
    const actual = this.seguimiento();
    return actual ? { corridaId: actual.corridaId, tipo: actual.tipo, avance: actual.datos.avance() } : null;
  });
  protected readonly sinConexion = computed(() => this.seguimiento()?.datos.sinConexion() ?? false);
  /** Si espera su turno, en lugar de la barra (SCR-006; AP-391). */
  protected readonly textoDeLaCola = (avance: Progreso): string =>
    `${enColaEnPalabras(avance.posicionEnCola, avance.corriendo)}; la suya empieza en cuanto termine una.`;
  /** La preparación que falló: su aviso ofrece volver a prepararla (UXA-31). */
  protected readonly fallida = signal<{ avance: Progreso; corte: CorteDeBanco | null } | null>(null);
  protected readonly puedeOperar = signal(false);
  /** El liquidador elegido, como señal, para el título de la tabla. */
  private readonly bancoElegido = signal<number | null>(null);
  protected readonly opcionesDeBanco = computed<OpcionDeFiltro[]>(() =>
    this.bancos().map((banco) => ({ valor: String(banco.id), texto: banco.nombre })),
  );
  protected readonly nombreDelBanco = computed(
    () => this.bancos().find((banco) => banco.id === this.bancoElegido())?.nombre ?? 'el liquidador',
  );

  constructor() {
    // Al terminar la corrida que se sigue, se pide su resultado una vez y se vuelven a leer los cortes
    effect(() => {
      const actual = this.seguimiento();
      const final = actual?.datos.final();
      if (!actual || !final) {
        return;
      }
      untracked(() => {
        this.seguimiento.set(null);
        if (final.estado === 'FALLIDA') {
          this.fallida.set({ avance: final, corte: this.corteDeLaCorrida() });
        }
        void this.ver(actual.corridaId);
      });
    });
    this.banco.valueChanges.subscribe((banco) => {
      this.bancoElegido.set(banco);
      void this.cargarCortes();
    });
  }

  async ngOnInit(): Promise<void> {
    this.puedeOperar.set(this.sesion.tieneRol(OPERAN));
    try {
      const bancos = await firstValueFrom(this.bancosApi.todos());
      this.bancos.set(bancos);
      this.banco.setValue(bancos.find((banco) => banco.codigo === 'diners')?.id ?? bancos[0]?.id ?? null);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  protected async cargarCortes(): Promise<void> {
    const banco = this.banco.value;
    if (banco === null) {
      return;
    }
    try {
      this.cortes.set(await firstValueFrom(this.cortesApi.delBanco(banco)));
      this.cortesCargados.set(true);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  protected readonly avisoSinFechas = AVISO_SIN_FECHAS_DE_LOS_VALES.charAt(0).toUpperCase() + AVISO_SIN_FECHAS_DE_LOS_VALES.slice(1) + '.';

  /** Las fechas de los vales del corte, tal como constan en los archivos; nulas si aún no se preparó (AP-442, AP-444). */
  protected fechas(corte: CorteDeBanco): string | null {
    return fechasDeLosVales(corte);
  }

  /** Cómo se nombra el corte en sus acciones: por las fechas de sus vales o, sin ellas, por su número. */
  protected nombreDeLaFila(corte: CorteDeBanco): string {
    const rango = this.fechas(corte);
    return rango === null ? `el corte ${corte.corteId}, por preparar` : `el corte del ${rango}`;
  }

  /** Adónde lleva el periodo de un corte: la pantalla pedida en el menú, si se pidió una; si no, el corte (AP-319). */
  protected destinoDelCorte(corte: CorteDeBanco): string {
    return this.pantallaPedida()?.delCorte(corte.corteId) ?? `/cortes/${corte.corteId}`;
  }

  /** Si la fila ofrece «Preparar»; si no, su acción es «Ver corte» (M12). */
  protected sePuedePreparar(corte: CorteDeBanco): boolean {
    return this.puedeOperar() && corte.estado === 'ABIERTO' && this.motivoParaNoPreparar(corte) === null;
  }

  /** Las demás acciones de un corte, en su menú: sin la que la fila ya muestra (CUI-09, M12). */
  protected acciones(corte: CorteDeBanco): AccionDeFila[] {
    const acciones: AccionDeFila[] = this.sePuedePreparar(corte)
      ? [{ texto: 'Ver corte', ejecutar: () => void this.router.navigate(['/cortes', corte.corteId]) }]
      : [];
    const ultima = corte.ultimaCorridaId;
    if (ultima !== null) {
      acciones.push(
        { texto: 'Ver resultado', ejecutar: () => void this.ver(ultima, corte, true) },
        { texto: 'Ver errores', ejecutar: () => void this.router.navigate(['/cortes', corte.corteId, 'errores']) },
      );
      if (this.puedeOperar()) {
        acciones.push({
          texto: 'Archivo para el ERP',
          ejecutar: () => void this.router.navigate(['/cortes', corte.corteId, 'erp']),
        });
      }
    }
    return acciones;
  }

  /** Lo que hace la corrida en curso, para el título de su tarjeta. */
  protected verboDe(tipo: string): string {
    return VERBOS[tipo] ?? 'Procesando';
  }

  protected elegirBanco(valor: string): void {
    this.banco.setValue(Number(valor));
  }

  /**
   * Preparar es la etapa 1 (AP-293): hay archivos validados del corte que esperan su preparación. Si no se puede,
   * el motivo va bajo «Archivos por preparar» y la acción de la fila es «Ver corte» (M12).
   */
  protected motivoParaNoPreparar(corte: CorteDeBanco): string | null {
    if (corte.ultimaCorridaEstado === 'EN_EJECUCION') {
      return 'Hay una corrida en curso';
    }
    if (corte.insumosPorConciliar === 0) {
      return 'Sin archivos nuevos que preparar';
    }
    return null;
  }

  /** El corte de la preparación que falló, como está ahora, y si se puede volver a preparar o por qué no. */
  protected readonly paraVolverAPreparar = computed(() => {
    const corte = this.fallida()?.corte;
    if (!corte || !this.puedeOperar()) {
      return null;
    }
    const actual = this.cortes().find((candidato) => candidato.corteId === corte.corteId) ?? corte;
    return { corte: actual, motivo: actual.estado === 'ABIERTO' ? this.motivoParaNoPreparar(actual) : 'El corte ya no está abierto' };
  });

  /** Volver a preparar el corte de una preparación que falló, desde su aviso (UXA-31). */
  protected async volverAPreparar(): Promise<void> {
    const volver = this.paraVolverAPreparar();
    if (volver && volver.motivo === null) {
      await this.preparar(volver.corte);
    }
  }

  /**
   * El corte cuya preparación se está enviando: su botón dice «Preparando…» y no responde a otro clic hasta que el
   * servidor contesta (F10 de la fase 04, AP-476). Solo mientras se envía: si se bloquea durante la corrida depende de
   * la regla del backend (AP-391), POR_CONFIRMAR.
   */
  protected readonly preparando = signal<number | null>(null);

  protected async preparar(corte: CorteDeBanco): Promise<void> {
    const banco = this.banco.value;
    if (
      banco === null ||
      !this.sePuedePreparar(corte) ||
      this.preparando() !== null
    ) {
      return;
    }
    this.error.set(null);
    this.fallida.set(null);
    this.preparando.set(corte.corteId);
    try {
      const lanzada = await firstValueFrom(this.corridasApi.lanzar(banco, corte.corteId, 'PREPARAR'));
      this.corrida.set(null);
      this.seguir(lanzada.corridaId, 'PREPARACION', corte);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.preparando.set(null);
    }
  }

  /**
   * Muestra la corrida bajo la tabla. Si la pidió la persona («Ver resultado»), el foco y la vista van a su título, como
   * al llegar a una pantalla (UXK-13; F46, AP-485); al terminar una corrida sola, el foco no se mueve.
   */
  protected async ver(corridaId: number, corte: CorteDeBanco | null = this.corteDeLaCorrida(), llevar = false): Promise<void> {
    this.corteDeLaCorrida.set(corte);
    try {
      const corrida = await firstValueFrom(this.corridasApi.corrida(corridaId));
      if (corrida.estado === 'EN_EJECUCION') {
        this.corrida.set(null);
        this.seguir(corridaId, corrida.tipo, corte);
      } else {
        this.resultadoPedido.set(llevar);
        this.corrida.set(corrida);
        await this.cargarCortes();
        if (llevar) {
          afterNextRender(
            () => {
              const titulo = this.elemento.nativeElement.querySelector<HTMLElement>('#titulo-corrida');
              titulo?.scrollIntoView?.({ block: 'start' });
              titulo?.focus({ preventScroll: true });
            },
            { injector: this.inyector },
          );
        }
      }
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  /** Sigue el avance de la corrida con el servicio común: ni un sondeo propio ni otro lanzamiento. */
  private seguir(corridaId: number, tipo: string, corte: CorteDeBanco | null): void {
    this.corteDeLaCorrida.set(corte);
    this.seguimiento.set({ corridaId, tipo, datos: this.progresoService.seguir(corridaId) });
  }
}
