import { Injectable, Provider } from '@angular/core';
import { DateAdapter, MAT_DATE_FORMATS, MAT_DATE_LOCALE, MatDateFormats, NativeDateAdapter } from '@angular/material/core';
import { MatDatepickerIntl } from '@angular/material/datepicker';

/** El formato en que se escribe y se muestra una fecha en un campo: día, mes y año, como en Ecuador. */
const FORMATO_DE_ENTRADA = 'dd/mm/aaaa';

const DD_MM_AAAA = /^(\d{1,2})\/(\d{1,2})\/(\d{4})$/;

/**
 * Las fechas de los campos en `dd/mm/aaaa` (plan de la iteración 2, 1.4). El adaptador nativo de Material lee el texto
 * con `Date.parse`, que entiende «09/12/2026» como 12 de septiembre; este lo lee como 9 de diciembre y rechaza los días
 * que no existen, como el 31/02. Sin dependencias: extiende el adaptador nativo.
 */
@Injectable()
export class AdaptadorDeFechas extends NativeDateAdapter {
  override parse(valor: unknown, formato?: unknown): Date | null {
    if (typeof valor !== 'string') {
      return super.parse(valor, formato);
    }
    const texto = valor.trim();
    if (texto === '') {
      return null;
    }
    const partes = DD_MM_AAAA.exec(texto);
    if (partes === null) {
      return this.invalid();
    }
    const [dia, mes, anio] = [Number(partes[1]), Number(partes[2]), Number(partes[3])];
    const fecha = new Date(anio, mes - 1, dia);
    const existe = fecha.getFullYear() === anio && fecha.getMonth() === mes - 1 && fecha.getDate() === dia;
    return existe ? fecha : this.invalid();
  }

  override format(fecha: Date, formato: object | string): string {
    if (formato !== FORMATO_DE_ENTRADA) {
      return super.format(fecha, formato as object);
    }
    if (!this.isValid(fecha)) {
      throw Error('AdaptadorDeFechas: no se puede escribir una fecha inválida.');
    }
    return `${dos(fecha.getDate())}/${dos(fecha.getMonth() + 1)}/${fecha.getFullYear()}`;
  }
}

/** Los textos del calendario de Material, en español: los de fábrica están en inglés. */
@Injectable()
export class TextosDelCalendario extends MatDatepickerIntl {
  override calendarLabel = 'Calendario';
  override openCalendarLabel = 'Abrir el calendario';
  override closeCalendarLabel = 'Cerrar el calendario';
  override prevMonthLabel = 'Mes anterior';
  override nextMonthLabel = 'Mes siguiente';
  override prevYearLabel = 'Año anterior';
  override nextYearLabel = 'Año siguiente';
  override prevMultiYearLabel = '24 años anteriores';
  override nextMultiYearLabel = '24 años siguientes';
  override switchToMonthViewLabel = 'Elegir la fecha';
  override switchToMultiYearViewLabel = 'Elegir el mes y el año';
  override startDateLabel = 'Fecha inicial';
  override endDateLabel = 'Fecha final';
  override comparisonDateLabel = 'Rango de comparación';

  override formatYearRangeLabel(inicio: string, fin: string): string {
    return `${inicio} a ${fin}`;
  }
}

const FORMATOS: MatDateFormats = {
  parse: { dateInput: FORMATO_DE_ENTRADA },
  display: {
    dateInput: FORMATO_DE_ENTRADA,
    monthLabel: { month: 'short' },
    monthYearLabel: { year: 'numeric', month: 'short' },
    dateA11yLabel: { year: 'numeric', month: 'long', day: 'numeric' },
    monthYearA11yLabel: { year: 'numeric', month: 'long' },
  },
};

/**
 * Lo que necesita un `mat-datepicker`. Va en los `providers` del componente que lo usa y no en `app.config.ts`: así no
 * entra en el paquete inicial y cada prueba del componente lo tiene sin declararlo.
 */
export function proveerFechas(): Provider[] {
  return [
    { provide: DateAdapter, useClass: AdaptadorDeFechas },
    { provide: MAT_DATE_LOCALE, useValue: 'es-EC' },
    { provide: MAT_DATE_FORMATS, useValue: FORMATOS },
    { provide: MatDatepickerIntl, useClass: TextosDelCalendario },
  ];
}

/** La fecha de un campo como la pide la API, `AAAA-MM-DD`, en el huso del navegador; sin fecha, texto vacío. */
export function aFechaDeLaApi(fecha: Date | null): string {
  if (fecha === null) {
    return '';
  }
  return `${fecha.getFullYear()}-${dos(fecha.getMonth() + 1)}-${dos(fecha.getDate())}`;
}

/** Una fecha `AAAA-MM-DD` de la API o de la dirección como fecha del campo; vacía o mal formada, nula. */
export function deFechaDeLaApi(texto: string | null | undefined): Date | null {
  const partes = /^(\d{4})-(\d{2})-(\d{2})$/.exec(texto ?? '');
  return partes === null ? null : new Date(Number(partes[1]), Number(partes[2]) - 1, Number(partes[3]));
}

function dos(numero: number): string {
  return String(numero).padStart(2, '0');
}
