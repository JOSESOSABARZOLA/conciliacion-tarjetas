import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { catchError, map, merge, of, Subject, switchMap, tap, timer } from 'rxjs';
import { OpcionesDeExportacion, VistaPreviaDeExportacion } from '../../core/api/contrato';
import { ExportacionesApi } from '../../core/api/exportaciones-api';
import { aFechaDeLaApi, proveerFechas } from '../../core/fechas/fechas';
import { conDiagnostico } from '../../core/http/con-diagnostico';
import { diagnosticoDe } from '../../core/http/problema';
import { Cargando } from '../../shared/cargando/cargando';
import { CifraDelControl, Control } from '../../shared/control/control';
import { Diagnostico, TarjetaDeDiagnostico } from '../../shared/diagnostico/diagnostico';
import { Dialogo } from '../../shared/dialogo/dialogo';
import { formatearImporte } from '../../shared/formato/formatos';
import { ImportePipe } from '../../shared/formato/importe-pipe';
import { Icono } from '../../shared/icono/icono';
import { AntesDeGenerar } from './antes-de-generar';

/** Lo que recibe la ventana: el corte, con su nombre para el encabezado, y lo que el servidor dice que hay por exportar. */
export interface DatosDeLaGeneracion {
  corteId: number;
  corte: string | null;
  opciones: OpcionesDeExportacion;
}

/** Se espera a que se termine de escribir la fecha antes de pedir la vista previa. */
const ESPERA_AL_ESCRIBIR = 300;

/**
 * Generar el archivo para el ERP (N11, M15): la fecha, lo que hay que decidir y el control contable en una sola ventana,
 * que ya es la confirmación. La vista previa se pide sola al elegir la fecha y cada vez que cambia la fecha o la casilla;
 * sin una al día, o con una regla sin cumplir, no se genera. La fecha empieza vacía: es un dato contable y lo pone quien
 * genera. Devuelve si se generó.
 */
@Component({
  selector: 'conc-generar-archivo',
  changeDetection: ChangeDetectionStrategy.OnPush,
  // El selector de fecha en dd/mm/aaaa (plan de la iteración 2, 1.4), solo donde se usa.
  providers: [proveerFechas()],
  imports: [
    AntesDeGenerar,
    Cargando,
    Control,
    Dialogo,
    Icono,
    ImportePipe,
    MatButtonModule,
    MatDatepickerModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
    TarjetaDeDiagnostico,
  ],
  template: `
    <form class="dialogo-formulario" [formGroup]="formulario" (ngSubmit)="generar()">
      <!-- Sin aviso de texto: solo hay una fecha y una casilla -->
      <conc-dialogo
        #marco
        titulo="Generar el archivo para el ERP"
        [sobretitulo]="datos.corte"
        [ocupado]="generando()"
        [error]="error()"
        [protegerTexto]="false"
      >
        <div class="columnas">
          <div class="decidir">
            <mat-form-field appearance="outline" class="fecha" hideRequiredMarker>
              <mat-label>Fecha contable (obligatorio)</mat-label>
              <input matInput [matDatepicker]="calendario" formControlName="fechaContable" placeholder="dd/mm/aaaa" />
              <mat-datepicker-toggle matIconSuffix [for]="calendario" />
              <mat-datepicker #calendario />
              @if (fechaContable.touched && fechaContable.invalid) {
                <mat-error><conc-icono nombre="exclamacion" />Elija la fecha contable: es obligatoria.</mat-error>
              }
            </mat-form-field>
            <ul class="por-exportar">
              @for (plantilla of datos.opciones.plantillas; track plantilla.plantilla) {
                <li>
                  Por exportar en {{ plantilla.plantilla }}: <strong>{{ plantilla.lineas }}</strong> líneas ·
                  <strong class="importe">{{ plantilla.total | importe }}</strong>
                </li>
              }
            </ul>
            <section aria-labelledby="titulo-antes-de-generar">
              <h3 id="titulo-antes-de-generar" class="titulo-seccion">Antes de generar</h3>
              <conc-antes-de-generar
                [corteId]="datos.corteId"
                [opciones]="datos.opciones"
                [vista]="vista()"
                [casilla]="confirmarParcial"
                (salir)="marco.pedirCierre()"
              />
            </section>
          </div>
          <section class="vista-previa" aria-label="Vista previa" [attr.aria-busy]="preparando()">
            @if (vista(); as previa) {
              <conc-control
                titulo="Control contable"
                [encabezado]="3"
                [incrustado]="true"
                [cifras]="cifras()"
                [cuadra]="previa.control.cuadra"
                [veredicto]="previa.control.cuadra ? 'Cuadra al centavo' : 'No cuadra'"
              />
              @for (plantilla of previa.preview; track plantilla.plantilla) {
                @if (plantilla.lineas.length > 0) {
                  <!-- Se desplaza por dentro, también con el teclado -->
                  <div class="caja-tabla lineas" tabindex="0" role="region" aria-label="Primeras líneas del archivo">
                    <table class="tabla tabla--financiera">
                      <caption>
                        {{ plantilla.lineas.length === 1 ? 'La primera línea' : 'Las primeras ' + plantilla.lineas.length + ' líneas' }}
                        de {{ plantilla.plantilla }}, tal como irán al archivo
                      </caption>
                      <thead>
                        <tr>
                          <th scope="col" class="numero">Línea</th>
                          @for (columna of columnas(); track columna) {
                            <th scope="col">{{ columna }}</th>
                          }
                        </tr>
                      </thead>
                      <tbody>
                        @for (linea of plantilla.lineas; track linea.nroLinea) {
                          <tr>
                            <td class="numero">{{ linea.nroLinea }}</td>
                            @for (columna of columnas(); track columna) {
                              <td class="mono">{{ linea.campos[columna] }}</td>
                            }
                          </tr>
                        }
                      </tbody>
                    </table>
                  </div>
                }
              }
            } @else if (falloDeLaVista(); as diagnostico) {
              <conc-diagnostico [diagnostico]="diagnostico" [reintentable]="true" (reintentar)="reintentar.next()" />
            } @else if (preparando()) {
              <conc-cargando forma="tabla" [lineas]="5" texto="Preparando la vista previa" />
            } @else {
              <h3 class="titulo-seccion">Control contable</h3>
              <p class="vacia">Elija la fecha contable para ver el control y las primeras líneas del archivo.</p>
            }
          </section>
        </div>
        <ng-container ngProjectAs="[dialogo-acciones]">
          <p id="motivo-generar" class="motivo" role="status">{{ motivo() }}</p>
          <button mat-button type="button" [disabled]="generando()" (click)="marco.pedirCierre()">Cancelar</button>
          <button
            mat-flat-button
            type="submit"
            [disabled]="generando() || motivo() !== null"
            [disabledInteractive]="true"
            [attr.aria-describedby]="motivo() ? 'motivo-generar' : null"
          >
            {{ generando() ? 'Generando…' : 'Generar el archivo' }}
          </button>
        </ng-container>
      </conc-dialogo>
    </form>
  `,
  styles: `
    .columnas {
      display: grid;
      grid-template-columns: minmax(0, 2fr) minmax(0, 3fr);
      gap: var(--conc-espacio-6);
    }
    .fecha {
      width: 100%;
    }
    .por-exportar {
      margin: 0 0 var(--conc-espacio-5);
      padding: 0;
      list-style: none;
    }
    h3 {
      margin: 0 0 var(--conc-espacio-2);
    }
    conc-control {
      display: block;
      margin-bottom: var(--conc-espacio-4);
    }
    .lineas {
      max-height: 18rem;
      overflow: auto;
    }
    .vacia {
      margin: 0;
      color: var(--conc-texto-secundario);
    }
    .motivo {
      flex: 1 1 16rem;
      margin: 0;
      font: var(--conc-tipo-ayuda);
      color: var(--conc-texto-secundario);
    }
  `,
})
export class GenerarArchivo {
  private readonly dialogo = inject<MatDialogRef<GenerarArchivo, true>>(MatDialogRef);
  private readonly api = inject(ExportacionesApi);
  protected readonly datos = inject<DatosDeLaGeneracion>(MAT_DIALOG_DATA);

  protected readonly fechaContable = new FormControl<Date | null>(null, { validators: [Validators.required] });
  protected readonly confirmarParcial = new FormControl(false, { nonNullable: true });
  protected readonly formulario = new FormGroup({
    fechaContable: this.fechaContable,
    confirmarParcial: this.confirmarParcial,
  });
  private readonly valores = toSignal(this.formulario.valueChanges, { initialValue: this.formulario.value });
  protected readonly vista = signal<VistaPreviaDeExportacion | null>(null);
  protected readonly falloDeLaVista = signal<Diagnostico | null>(null);
  protected readonly preparando = signal(false);
  protected readonly generando = signal(false);
  protected readonly error = signal<Diagnostico | null>(null);
  protected readonly reintentar = new Subject<void>();

  constructor() {
    // Con un cambio, la vista previa anterior deja de valer en el acto y su petición se cancela
    merge(this.formulario.valueChanges.pipe(map(() => ESPERA_AL_ESCRIBIR)), this.reintentar.pipe(map(() => 0)))
      .pipe(
        tap(() => {
          this.vista.set(null);
          this.falloDeLaVista.set(null);
          this.error.set(null);
          this.preparando.set(this.fechaContable.valid);
        }),
        switchMap((espera) =>
          this.fechaContable.valid
            ? timer(espera).pipe(
                switchMap(() =>
                  this.api.previsualizar(this.datos.corteId, aFechaDeLaApi(this.fechaContable.value), this.confirmarParcial.value),
                ),
                map((vista) => ({ vista, fallo: null })),
                catchError((error: unknown) => of({ vista: null, fallo: diagnosticoDe(error) })),
              )
            : of({ vista: null, fallo: null }),
        ),
        takeUntilDestroyed(),
      )
      .subscribe(({ vista, fallo }) => {
        this.vista.set(vista);
        this.falloDeLaVista.set(fallo);
        this.preparando.set(false);
      });
  }

  /**
   * Por qué no se puede generar todavía, o nulo. Sale de lo que dice el servidor: solo se compara el conteo con cero, no
   * se suma. Al generar, el servidor lo vuelve a comprobar.
   */
  protected readonly motivo = computed(() => {
    const { plantillas, erroresPendientes } = this.datos.opciones;
    if (plantillas.length > 0 && plantillas.every((plantilla) => plantilla.lineas === 0)) {
      return 'Todo lo conciliado ya está en un archivo generado.';
    }
    const { fechaContable, confirmarParcial } = this.valores();
    if (!fechaContable) {
      return 'Elija la fecha contable.';
    }
    if (erroresPendientes > 0 && !confirmarParcial) {
      const errores = erroresPendientes === 1 ? 'Queda 1 error abierto' : `Quedan ${erroresPendientes} errores abiertos`;
      return `${errores}: resuélvalos o marque «Exportar solo lo conciliado».`;
    }
    if (this.falloDeLaVista()) {
      return 'Sin la vista previa no se puede generar: vuelva a intentarla.';
    }
    const vista = this.vista();
    if (!vista) {
      return 'Preparando la vista previa…';
    }
    return vista.validaciones.every((una) => una.ok) ? null : 'Hay reglas que no se cumplen: revíselas en «Antes de generar».';
  });

  /** El control contable, con las cifras del servidor tal cual (UXC-25; RNF-075). */
  protected readonly cifras = computed<CifraDelControl[]>(() => {
    const control = this.vista()?.control;
    return control
      ? [
          { etiqueta: 'Total del liquidador', valor: formatearImporte(control.banco) },
          { etiqueta: 'Cuentas por cobrar del archivo', valor: formatearImporte(control.cxc) },
          { etiqueta: 'Resto (vales que no se exportan ahora)', valor: formatearImporte(control.erroresMasSobrantes) },
          { etiqueta: 'Diferencias aceptadas con el importe del ERP', valor: formatearImporte(control.diferenciasAceptadas) },
        ]
      : [];
  });

  /** Las columnas, en el orden del archivo. */
  protected readonly columnas = computed(() => Object.keys(this.vista()?.preview[0]?.lineas[0]?.campos ?? {}));

  protected async generar(): Promise<void> {
    if (this.generando() || this.motivo() !== null) {
      this.fechaContable.markAsTouched();
      return;
    }
    this.generando.set(true);
    this.error.set(null);
    try {
      await conDiagnostico(
        this.api.generar(this.datos.corteId, aFechaDeLaApi(this.fechaContable.value), this.confirmarParcial.value),
      );
      this.dialogo.close(true);
    } catch (error) {
      this.error.set(error as Diagnostico);
      this.generando.set(false);
    }
  }
}
