package com.veris.conciliacion.core.parsing;

import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.expresiones.Valor;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Lo que sale de normalizar un archivo con su layout. Cada fila leída acaba en uno solo de cuatro sitios: voucher,
 * excluida por un filtro, apartada por un tipo de registro desconocido u observada por un valor que no se puede
 * transformar. Así, {@link #registrosLeidos()} es su suma (CA-016-02).
 *
 * @param registrosLeidos las filas de datos de la hoja, sin las vacías
 * @param vouchers los registros de detalle normalizados
 * @param liquidaciones los vouchers agrupados por liquidación y marca, con sus totales
 * @param excluidos cuántas filas excluyó cada filtro, por su id
 * @param apartados las filas de un tipo de registro desconocido (CA-016-04)
 * @param observadas las filas con un valor que no se pudo transformar (CA-017-03)
 * @param descuadres los bloques cuyo total no es la suma de su detalle (AP-188 b); con alguno, el archivo se rechaza
 * @param declarado lo que declara el archivo en sus registros de total, si el layout tiene cuadre por bloque: es el
 *     total del banco de la ecuación de control (AP-191, decisión 6)
 * @param avisos lo que conviene saber de una fila sin que cambie el sitio donde acaba: por ejemplo, una fecha de pago
 *     del registro de inicio que no es una fecha (AP-285). No cuentan en {@link #registrosLeidos()}
 * @param porRevisar los vales leídos de un bloque que no cuadra cuyas cifras no cumplen las fórmulas del pack: por dónde
 *     empezar a buscar la diferencia (AP-541). También son vouchers: no cuentan en {@link #registrosLeidos()}
 */
public record ResultadoNormalizacion(
        int registrosLeidos,
        List<VoucherNormalizado> vouchers,
        List<LiquidacionNormalizada> liquidaciones,
        Map<String, Integer> excluidos,
        List<Anotacion> apartados,
        List<Anotacion> observadas,
        List<String> descuadres,
        Optional<TotalDeclarado> declarado,
        List<Anotacion> avisos,
        List<Anotacion> porRevisar) {

    /** Una fila que no llega a voucher, con su motivo y sin su contenido. */
    public record Anotacion(int linea, String motivo) {}

    /**
     * Un registro de detalle normalizado.
     *
     * @param linea su número en la hoja
     * @param campos los valores canónicos, ya transformados
     * @param raw el registro original por nombre de columna, sin las columnas con datos personales
     * @param valoresOriginales el valor original de cada campo que una transformación cambió (RB-7)
     * @param hashLinea la huella del registro original, en hexadecimal
     */
    public record VoucherNormalizado(
            int linea,
            Map<String, Valor> campos,
            Map<String, String> raw,
            Map<String, String> valoresOriginales,
            String hashLinea) {

        public VoucherNormalizado {
            campos = Map.copyOf(campos);
            raw = Map.copyOf(raw);
            valoresOriginales = Map.copyOf(valoresOriginales);
        }

        public Optional<String> texto(String campo) {
            return campos.get(campo) instanceof Valor.Texto texto ? Optional.of(texto.valor()) : Optional.empty();
        }

        public Optional<LocalDate> fecha(String campo) {
            return campos.get(campo) instanceof Valor.Fecha fecha ? Optional.of(fecha.valor()) : Optional.empty();
        }

        public Optional<Money> importe(String campo) {
            return campos.get(campo) instanceof Valor.Numero numero
                    ? Optional.of(Money.exacto(numero.valor()))
                    : Optional.empty();
        }
    }

    /**
     * Una liquidación del archivo: los vouchers de un mismo número de liquidación y una misma marca.
     *
     * @param marca la de sus vouchers, o vacía si el archivo no la da
     * @param fechaPago la que declara el liquidador en el registro de inicio de su bloque (AP-285); vacía si no la trae,
     *     si no es una fecha o si sus bloques declaran fechas distintas
     */
    public record LiquidacionNormalizada(
            String numeroLiquidacion,
            Optional<String> marca,
            int vouchers,
            Money totalBruto,
            Money totalComision,
            Money totalIva,
            Money totalRenta,
            Money totalNeto,
            Optional<LocalDate> fechaPago) {}

    /**
     * Lo que declara el archivo del banco, independiente de lo que se pudo normalizar: una fila de detalle que no llega
     * a voucher sigue contando aquí, y la ecuación de control lo muestra.
     *
     * @param registrosDeDetalle las filas del tipo de detalle, se hayan podido normalizar o no
     * @param importes la suma de cada importe del cuadre en los registros de total
     * @param rechazados la suma de cada importe en los vales que rechazó el liquidador y que sus totales no incluyen,
     *     aunque estén en el detalle (AP-409); vacío si no hay ninguno
     */
    public record TotalDeclarado(int registrosDeDetalle, Map<String, Money> importes, Map<String, Money> rechazados) {

        public TotalDeclarado {
            importes = Map.copyOf(importes);
            rechazados = Map.copyOf(rechazados);
        }
    }

    public ResultadoNormalizacion {
        vouchers = List.copyOf(vouchers);
        liquidaciones = List.copyOf(liquidaciones);
        excluidos = Map.copyOf(excluidos);
        apartados = List.copyOf(apartados);
        observadas = List.copyOf(observadas);
        descuadres = List.copyOf(descuadres);
        avisos = List.copyOf(avisos);
        porRevisar = List.copyOf(porRevisar);
    }

    public boolean cuadra() {
        return descuadres.isEmpty();
    }

    public int totalExcluidos() {
        return excluidos.values().stream().mapToInt(Integer::intValue).sum();
    }

    /** La fecha más reciente de los vouchers en el campo dado: la del corte provisional (AP-188). */
    public Optional<LocalDate> fechaMasReciente(String campo) {
        return vouchers.stream()
                .map(voucher -> voucher.fecha(campo))
                .flatMap(Optional::stream)
                .max(LocalDate::compareTo);
    }

    /** La suma de un importe en todos los vouchers. */
    public Money total(String campo) {
        return vouchers.stream()
                .map(voucher -> voucher.importe(campo))
                .flatMap(Optional::stream)
                .reduce(Money.CERO, Money::mas);
    }
}
