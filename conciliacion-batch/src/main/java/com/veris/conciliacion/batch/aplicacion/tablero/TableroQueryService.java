package com.veris.conciliacion.batch.aplicacion.tablero;

import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.DetalleDeCorrida;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.ResultadosDeCorrida;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.UltimaCorrida;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.UltimaDelCorte;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService.CorteDeBanco;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionQueryService;
import com.veris.conciliacion.batch.aplicacion.errores.SobranteQueryService;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Resultado;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Resumen;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Vista;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El tablero por banco (SCR-002, HU-050): una tarjeta por liquidador con el corte de la semana y lo que queda por
 * hacer. Solo lee, a través de los servicios de consulta de cada componente.
 */
@Service
public class TableroQueryService {

    /** Liquidaciones que una persona debe decidir frente al estado de cuenta: las de color amarillo (AP-536). */
    public static final String LIQUIDACIONES_POR_DECIDIR = "LIQUIDACIONES_POR_DECIDIR";

    /** Liquidaciones sin su pago en el estado de cuenta: las de color rojo (AP-536). */
    public static final String LIQUIDACIONES_SIN_PAGO = "LIQUIDACIONES_SIN_PAGO";

    /** Errores por corregir, en la bandeja del corte. */
    public static final String ERRORES = "ERRORES";

    /** Cruces débiles por confirmar. */
    public static final String DEBILES = "DEBILES";

    private final CatalogoQueryService catalogos;
    private final CorteQueryService cortes;
    private final CorridaQueryService corridas;
    private final ErrorConciliacionQueryService errores;
    private final EstadoDeCuentaQueryService estadosDeCuenta;
    private final IngestaQueryService ingesta;
    private final VoucherQueryService vouchers;
    private final SobranteQueryService sobrantes;

    public TableroQueryService(
            CatalogoQueryService catalogos,
            CorteQueryService cortes,
            CorridaQueryService corridas,
            ErrorConciliacionQueryService errores,
            EstadoDeCuentaQueryService estadosDeCuenta,
            IngestaQueryService ingesta,
            VoucherQueryService vouchers,
            SobranteQueryService sobrantes) {
        this.catalogos = catalogos;
        this.cortes = cortes;
        this.corridas = corridas;
        this.errores = errores;
        this.estadosDeCuenta = estadosDeCuenta;
        this.ingesta = ingesta;
        this.vouchers = vouchers;
        this.sobrantes = sobrantes;
    }

    /**
     * El estado del corte de un liquidador. El porcentaje de cruce sale de su última corrida; los recuentos, de
     * cómo está el corte ahora (AP-536).
     *
     * @param causaSemaforo por qué el semáforo no está en verde; vacía si lo está
     * @param estadoCuenta cómo van sus liquidaciones frente al estado de cuenta (AP-286); vacío si no hay ningún estado
     *     de cuenta cargado o el corte no tiene liquidaciones
     */
    public record TarjetaDeBanco(
            long bancoId,
            Semaforo semaforo,
            Optional<CausaDelSemaforo> causaSemaforo,
            long corteId,
            String estadoCorte,
            LocalDate fechaDesde,
            LocalDate fechaHasta,
            Optional<BigDecimal> pctCruce,
            long errores,
            long debiles,
            long sobrantes,
            Optional<EstadoDeCuentaDeLaTarjeta> estadoCuenta) {}

    /**
     * Las liquidaciones del corte frente al estado de cuenta, para la tarjeta (SCR-002; AP-286): cuántas hay, cuántas
     * concilió una persona (con o sin una diferencia aceptada) y cuántas hay de cada color del semáforo de SCR-011.
     */
    public record EstadoDeCuentaDeLaTarjeta(
            int liquidaciones, int conciliadas, int verde, int amarillo, int rojo, int gris) {

        /**
         * @param hayEstadoDeCuenta si hay algún estado de cuenta cargado; sin él, la vista no se calcula
         * @param vista la del corte en SCR-011, la misma que ve la analista
         */
        static Optional<EstadoDeCuentaDeLaTarjeta> de(boolean hayEstadoDeCuenta, Supplier<Optional<Vista>> vista) {
            if (!hayEstadoDeCuenta) {
                return Optional.empty();
            }
            return vista.get()
                    .filter(delCorte -> !delCorte.liquidaciones().isEmpty())
                    .map(delCorte -> {
                        Resumen resumen = delCorte.resumen();
                        return new EstadoDeCuentaDeLaTarjeta(
                                delCorte.liquidaciones().size(),
                                resumen.de(Resultado.CONFIRMADA) + resumen.de(Resultado.CONFIRMADA_CON_DIFERENCIA),
                                resumen.de(EstadoDeCuentaQueryService.Semaforo.VERDE),
                                resumen.de(EstadoDeCuentaQueryService.Semaforo.AMARILLO),
                                resumen.de(EstadoDeCuentaQueryService.Semaforo.ROJO),
                                resumen.de(EstadoDeCuentaQueryService.Semaforo.GRIS));
                    });
        }
    }

    /** Un pendiente del tablero: de qué tipo, de qué corte y cuántos. */
    public record TrabajoPendiente(String tipo, long bancoId, long corteId, long cantidad) {}

    public record Tablero(List<TarjetaDeBanco> tarjetas, List<TrabajoPendiente> trabajoPendiente) {}

    /**
     * @param semana un día de la semana que se consulta; sin él, el corte más reciente de cada liquidador
     * @return una tarjeta por liquidador con corte en esa semana, las más urgentes primero
     */
    @Transactional(readOnly = true)
    public Tablero tablero(Optional<LocalDate> semana) {
        boolean hayEstadoDeCuenta = ingesta.hayEstadoDeCuenta();
        List<TarjetaDeBanco> tarjetas = catalogos.bancos().stream()
                .flatMap(banco -> corteDeLaSemana(banco.id(), semana).stream())
                .map(corte -> tarjeta(corte, hayEstadoDeCuenta))
                .sorted(Comparator.comparingInt(
                                (TarjetaDeBanco tarjeta) -> tarjeta.semaforo().urgencia())
                        .reversed()
                        .thenComparingLong(TarjetaDeBanco::bancoId))
                .toList();
        return new Tablero(tarjetas, pendientes(tarjetas));
    }

    private Optional<CorteDeBanco> corteDeLaSemana(long bancoId, Optional<LocalDate> semana) {
        List<CorteDeBanco> delBanco = cortes.delBanco(bancoId);
        if (semana.isEmpty()) {
            return delBanco.stream().findFirst();
        }
        LocalDate dia = semana.get();
        return delBanco.stream()
                .filter(corte -> !dia.isBefore(corte.fechaDesde()) && !dia.isAfter(corte.fechaHasta()))
                .findFirst();
    }

    private TarjetaDeBanco tarjeta(CorteDeBanco corte, boolean hayEstadoDeCuenta) {
        Optional<UltimaCorrida> completada = corridas.ultimaCompletada(corte.id());
        Optional<ResultadosDeCorrida> resultados =
                completada.flatMap(corrida -> corridas.detalle(corrida.id())).flatMap(DetalleDeCorrida::resultados);
        long abiertos = errores.abiertosDelCorte(corte.id());
        Optional<CausaDelSemaforo> causa = CausaDelSemaforo.de(
                corridas.ultimaDelCorte(corte.id()).map(UltimaDelCorte::estado),
                completada.map(UltimaCorrida::cuadra),
                abiertos);
        return new TarjetaDeBanco(
                corte.bancoId(),
                Semaforo.de(causa),
                causa,
                corte.id(),
                corte.estado(),
                corte.fechaDesde(),
                corte.fechaHasta(),
                resultados.flatMap(CorridaQueryService::pctCruce),
                abiertos,
                vouchers.propuestasDebilesDelCorte(corte.id()),
                sobrantes.sinExportarDelCorte(corte.id()),
                EstadoDeCuentaDeLaTarjeta.de(hayEstadoDeCuenta, () -> estadosDeCuenta.vista(corte.id())));
    }

    /** Lo que queda por hacer en cada tarjeta, en el mismo orden: primero el banco y después los vales (AP-536). */
    private static List<TrabajoPendiente> pendientes(List<TarjetaDeBanco> tarjetas) {
        List<TrabajoPendiente> pendientes = new ArrayList<>();
        for (TarjetaDeBanco tarjeta : tarjetas) {
            Optional<EstadoDeCuentaDeLaTarjeta> cuenta = tarjeta.estadoCuenta();
            agregar(
                    pendientes,
                    LIQUIDACIONES_POR_DECIDIR,
                    tarjeta,
                    cuenta.map(EstadoDeCuentaDeLaTarjeta::amarillo).orElse(0));
            agregar(
                    pendientes,
                    LIQUIDACIONES_SIN_PAGO,
                    tarjeta,
                    cuenta.map(EstadoDeCuentaDeLaTarjeta::rojo).orElse(0));
            agregar(pendientes, ERRORES, tarjeta, tarjeta.errores());
            agregar(pendientes, DEBILES, tarjeta, tarjeta.debiles());
        }
        return List.copyOf(pendientes);
    }

    private static void agregar(List<TrabajoPendiente> pendientes, String tipo, TarjetaDeBanco tarjeta, long cantidad) {
        if (cantidad > 0) {
            pendientes.add(new TrabajoPendiente(tipo, tarjeta.bancoId(), tarjeta.corteId(), cantidad));
        }
    }
}
