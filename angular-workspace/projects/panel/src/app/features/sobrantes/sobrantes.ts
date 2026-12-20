import { Cargando } from '../../shared/cargando/cargando';
import { EstadoVacio, lineaDeFiltros } from '../../shared/estado-vacio/estado-vacio';
import { estadoLegible } from '../../shared/estado/catalogo-de-estados';
import { EtiquetaDeEstado } from '../../shared/estado/etiqueta-de-estado';
import { FechaPipe } from '../../shared/formato/fecha-pipe';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Avisos } from '../../core/avisos/avisos';
import { afterNextRender, Component, computed, ElementRef, inject, Injector, input, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { OpcionDeFiltro } from '../../shared/chips-de-filtro/chips-de-filtro';
import { Encabezado } from '../../shared/encabezado/encabezado';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { Pagina, Sobrante } from '../../core/api/contrato';
import { SobrantesApi } from '../../core/api/sobrantes-api';
import { diagnosticoDe } from '../../core/http/problema';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { OPERAN } from '../../core/sesion/guardas';
import { Sesion } from '../../core/sesion/sesion';
import { BarraDeSeleccion } from '../../shared/barra-de-seleccion/barra-de-seleccion';
import { confirmar } from '../../shared/confirmacion/confirmacion';
import { justificar } from '../../shared/dialogo-con-justificacion/dialogo-con-justificacion';
import { escribirLista, EsquemaDeLista, leerLista } from '../../shared/estado-de-lista/estado-de-lista';
import { Filtros } from '../../shared/filtros/filtros';
import { formatearFecha, formatearImporte } from '../../shared/formato/formatos';
import { FilaNoHecha, ResultadoDeLote } from '../../shared/resultado-de-lote/resultado-de-lote';
import { contextoDelCorte, CortesConocidos, tituloConLiquidador } from '../../core/marco/cortes-conocidos';
import { Paginacion } from '../../shared/paginacion/paginacion';

const TAMANO_DE_PAGINA = 50;

/** Los estados del sobrante en el orden del filtro; el nombre sale del catálogo único (CUI-22). */
const ESTADOS_DEL_SOBRANTE = ['REGISTRADO', 'EXPORTADO', 'CONTABILIZADO', 'RECLAMADO', 'DEVUELTO', 'ANULADO'];

/**
 * El estado y la página en la dirección (UXD-24); el corte ya llega en ella (`?corteId=`) y se conserva. Vacío es
 * «Todos los estados». Lo que no se reconoce se ignora (DEC-014).
 */
const LISTA_EN_LA_DIRECCION = {
  estado: { tipo: 'opcion', parametro: 'estado', opciones: ['', ...ESTADOS_DEL_SOBRANTE] },
  pagina: { tipo: 'pagina', parametro: 'page' },
} as const satisfies EsquemaDeLista;

/**
 * SCR-010: los sobrantes, activos e histórico, con su verificación (VF-28) y su texto contable; derivar los
 * registrados y devolver uno a errores (HU-039, HU-040; AP-225). Exportarlos llega con la exportación.
 */
@Component({
  selector: 'conc-sobrantes',
  imports: [
    Paginacion,
    TarjetaDeDiagnostico,
    Cargando,
    EstadoVacio,
    EtiquetaDeEstado,
    FechaPipe,
    ImportePipe,
    RouterLink,
    BarraDeSeleccion,
    Filtros,
    ResultadoDeLote,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatSelectModule,
    ReactiveFormsModule,
    Encabezado,
  ],
  templateUrl: './sobrantes.html',
  styles: `
    /* La primera columna queda fija al desplazar la tabla a lo ancho (UXS-11) */
    .columna-fija {
      position: sticky;
      inset-inline-start: 0;
      z-index: 1;
      background: var(--conc-superficie);
    }
    /* El texto contable, en dos líneas; completo para el lector de pantalla y al pasar el puntero */
    .texto-contable {
      min-width: 9rem;
      max-width: 12rem;
    }
    /* La verificación, estrecha, para que las acciones quepan en la caja a 1440 px */
    .verificacion {
      min-width: 10rem;
    }
    .texto-contable span {
      display: -webkit-box;
      -webkit-box-orient: vertical;
      -webkit-line-clamp: 2;
      overflow: hidden;
    }
    conc-resultado-de-lote {
      display: block;
      margin-bottom: var(--conc-espacio-4);
    }
  `,
})
export class Sobrantes implements OnInit {
  private readonly sobrantes = inject(SobrantesApi);
  private readonly avisos = inject(Avisos);
  private readonly sesion = inject(Sesion);
  private readonly dialogo = inject(MatDialog);
  private readonly ruta = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly inyector = inject(Injector);
  private readonly elemento = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly enLaDireccion = leerLista(this.ruta.snapshot.queryParamMap, LISTA_EN_LA_DIRECCION);

  /** El corte, si se llega desde uno (`?corteId=`). */
  readonly corteId = input<string | undefined>(undefined);

  protected readonly corte = computed(() => (this.corteId() ? Number(this.corteId()) : null));
  private readonly cortesConocidos = inject(CortesConocidos);
  /** Con un corte, su liquidador y sus fechas, como el prototipo (iteración 2, 1.6); sin corte, todos los sobrantes. */
  protected readonly titulo = computed(() =>
    tituloConLiquidador('Sobrantes', this.cortesConocidos.delCorte(this.corte())),
  );
  protected readonly contexto = computed(() =>
    contextoDelCorte(
      this.cortesConocidos.delCorte(this.corte()),
      'vales que el liquidador pagó pero que no tienen registro en el ERP. Se derivan a otras cuentas por pagar o ' +
        'vuelven a la bandeja de errores.',
    ),
  );
  /** El estado elegido; vacío es «Todos los estados», que la lista muestra (con `null`, `mat-select` quedaría en blanco). */
  protected readonly estado = new FormControl<string>(this.enLaDireccion.estado, { nonNullable: true });
  /** El estado elegido, como señal, para el resumen de los filtros activos. */
  private readonly estadoElegido = signal(this.enLaDireccion.estado as string);
  /** Los filtros activos, en palabras, para el resumen de `conc-filtros`. */
  protected readonly activos = computed(() => {
    const estado = this.estadoElegido();
    return estado ? [`Estado: ${estadoLegible('sobrante', estado).etiqueta}`] : [];
  });
  /** Los estados como chips, sin conteo: el contrato no lo trae (C6). */
  protected readonly opcionesDeEstado: OpcionDeFiltro[] = [
    { valor: '', texto: 'Todos los estados' },
    ...ESTADOS_DEL_SOBRANTE.map((valor) => ({ valor, texto: estadoLegible('sobrante', valor).etiqueta })),
  ];
  protected readonly pagina = signal<Pagina<Sobrante> | null>(null);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly puedeOperar = signal(false);
  protected readonly trabajando = signal(false);
  protected readonly seleccion = signal<ReadonlySet<number>>(new Set());
  /** El resultado de derivar en lote, sobrante por sobrante (UXC-29). */
  protected readonly lote = signal<{ hechas: number; elegidas: number; noHechas: FilaNoHecha[] } | null>(null);
  /** Los que se pueden elegir: los registrados de la página. */
  protected readonly registrados = computed(() =>
    (this.pagina()?.content ?? []).filter((sobrante) => sobrante.estado === 'REGISTRADO'),
  );

  constructor() {
    this.estado.valueChanges.pipe(takeUntilDestroyed()).subscribe((estado) => {
      this.estadoElegido.set(estado);
      this.lote.set(null);
      void this.verPagina(0);
    });
  }

  /** Los filtros activos en una línea, para el vacío «sin resultados» (plan de la iteración 2, 1.2). */
  protected textoDeLosFiltros(): string | null {
    const estado = this.estado.value;
    return lineaDeFiltros(estado ? [`estado «${estadoLegible('sobrante', estado).etiqueta}»`] : []);
  }

  protected limpiarFiltros(): void {
    this.estado.setValue('');
  }

  async ngOnInit(): Promise<void> {
    this.puedeOperar.set(this.sesion.tieneRol(OPERAN));
    const corte = this.corte();
    if (corte !== null) {
      // El corte llega como parámetro de la dirección y no de la ruta: las migas no lo piden, así que lo pide la pantalla
      this.cortesConocidos.pedir(String(corte));
    }
    await this.verPagina(this.enLaDireccion.pagina, false);
  }


  protected verificacion(sobrante: Sobrante): string {
    const { sinCruce, sinCuentaPorCobrar, sinPropuestaDebil } = sobrante.verificacion;
    if (sinCruce && sinCuentaPorCobrar && sinPropuestaDebil) {
      return 'Sin cruce, sin cuenta por cobrar en ningún banco y sin propuesta débil';
    }
    const fallas = [
      sinCruce ? null : 'tiene un cruce',
      sinCuentaPorCobrar ? null : 'hay una cuenta por cobrar candidata',
      sinPropuestaDebil ? null : 'tiene una propuesta débil pendiente',
    ].filter((falla) => falla !== null);
    return 'Revisar: ' + fallas.join('; ');
  }

  protected async verPagina(numero: number, escribir = true): Promise<void> {
    this.seleccion.set(new Set());
    if (escribir) {
      void this.router.navigate([], {
        relativeTo: this.ruta,
        queryParams: escribirLista({ estado: this.estado.value, pagina: numero }, LISTA_EN_LA_DIRECCION),
        queryParamsHandling: 'merge',
      });
    }
    try {
      this.pagina.set(
        await firstValueFrom(this.sobrantes.lista(this.corte(), this.estado.value || null, numero, TAMANO_DE_PAGINA)),
      );
      this.error.set(null);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    }
  }

  protected elegir(sobrante: Sobrante, elegido: boolean): void {
    const nueva = new Set(this.seleccion());
    if (elegido) {
      nueva.add(sobrante.id);
    } else {
      nueva.delete(sobrante.id);
    }
    this.seleccion.set(nueva);
  }

  protected quitarSeleccion(): void {
    this.seleccion.set(new Set());
  }

  /**
   * Derivar los elegidos: el diálogo dice cuántos y el valor de cada uno, sin total, porque el panel no suma (UXS-11).
   * El resultado se muestra sobrante por sobrante (UXC-29).
   */
  protected async derivar(): Promise<void> {
    const elegidos = this.registrados().filter((sobrante) => this.seleccion().has(sobrante.id));
    if (elegidos.length === 0) {
      return;
    }
    const varios = elegidos.length !== 1;
    const respuesta = await confirmar(this.dialogo, {
      titulo: `Derivar ${elegidos.length} ${varios ? 'sobrantes' : 'sobrante'} a otras cuentas por pagar`,
      consecuencia: `${varios ? 'Pasan' : 'Pasa'} a otras cuentas por pagar y se ${varios ? 'exportan' : 'exporta'} con el archivo para el ERP.`,
      accion: 'Derivar',
      resumen: elegidos.map((sobrante) => ({
        etiqueta: `Sobrante ${sobrante.id}`,
        valor: `${formatearImporte(sobrante.valor)} · ${formatearFecha(sobrante.fecha)} · ${sobrante.bancoLiquidador}`,
      })),
    });
    if (respuesta === null) {
      return;
    }
    this.trabajando.set(true);
    try {
      const resultado = await firstValueFrom(this.sobrantes.derivar(elegidos.map((sobrante) => sobrante.id)));
      const derivados = new Set(resultado.derivados.map((derivado) => derivado.sobranteId));
      // El contrato solo devuelve los derivados: de los demás no hay motivo, y no se inventa
      this.lote.set({
        hechas: derivados.size,
        elegidas: elegidos.length,
        noHechas: elegidos
          .filter((sobrante) => !derivados.has(sobrante.id))
          .map((sobrante) => ({
            objeto: `Sobrante ${sobrante.id} (${formatearImporte(sobrante.valor)})`,
            motivo: 'La respuesta no lo incluye entre los derivados; revise su estado en la lista',
          })),
      });
      this.error.set(null);
      await this.verPagina(this.pagina()?.page ?? 0, false);
    } catch (error) {
      this.error.set(diagnosticoDe(error));
    } finally {
      this.trabajando.set(false);
    }
  }

  /** Devolver a errores con el diálogo común con justificación (UXC-10): es destructiva y queda quién y por qué. */
  protected async devolver(sobrante: Sobrante): Promise<void> {
    const indice = (this.pagina()?.content ?? []).findIndex((otro) => otro.id === sobrante.id);
    let errorNuevo: number | null = null;
    const motivo = await justificar(this.dialogo, {
      titulo: 'Devolver el sobrante a errores',
      consecuencia:
        'El sobrante se anula y su vale vuelve a la bandeja de errores con un error nuevo. Queda quién y por qué.',
      objeto: [`Sobrante ${sobrante.id}: ${formatearImporte(sobrante.valor)} · ${formatearFecha(sobrante.fecha)} · ${sobrante.bancoLiquidador}`],
      accion: 'Devolver',
      destructiva: true,
      etiqueta: 'Motivo',
      guardar: async (texto) => {
        try {
          errorNuevo = (await firstValueFrom(this.sobrantes.devolver(sobrante.id, texto))).id;
        } catch (error) {
          throw diagnosticoDe(error);
        }
      },
    });
    if (motivo === null) {
      return;
    }
    this.avisos.exito(`El sobrante volvió a errores como el error ${errorNuevo}.`);
    this.error.set(null);
    await this.verPagina(this.pagina()?.page ?? 0, false);
    this.enfocarDespues(sobrante.id, indice);
  }

  /** Tras devolver un sobrante, el foco pasa a la fila que ocupa su lugar; si no queda ninguna, al título (UXK-12). */
  private enfocarDespues(id: number, indice: number): void {
    afterNextRender(
      () => {
        const raiz = this.elemento.nativeElement;
        const filas = Array.from(raiz.querySelectorAll<HTMLElement>('tbody tr[data-sobrante]'));
        const destino = filas.find((fila) => fila.dataset['sobrante'] === String(id)) ?? filas[Math.min(Math.max(indice, 0), filas.length - 1)];
        const enfocable = destino?.querySelector<HTMLElement>('button, input');
        if (enfocable) {
          enfocable.focus();
        } else {
          raiz.querySelector<HTMLElement>('h1')?.focus();
        }
      },
      { injector: this.inyector },
    );
  }
}
