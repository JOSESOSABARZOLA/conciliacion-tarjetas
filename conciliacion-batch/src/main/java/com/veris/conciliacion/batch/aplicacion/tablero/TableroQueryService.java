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
import com.veris.conciliacion.core.control.TerminoDeControl;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El tablero por banco (SCR-002, HU-050): una tarjeta por liquidador con el corte de la semana y lo que queda por
 * hacer. Solo lee, a través de los servicios de consulta de cada componente.
 */
@Service
public class TableroQueryService {

    /** Errores por corregir, en la bandeja del corte. */
    public static final String ERRORES = "ERRORES";

    /** Cruces débiles por confirmar. */
    public static final String DEBILES = "DEBILES";

    private final CatalogoQueryService catalogos;
    private final CorteQueryService cortes;
    private final CorridaQueryService corridas;
    private final ErrorConciliacionQueryService errores;

    public TableroQueryService(
            CatalogoQueryService catalogos,
            CorteQueryService cortes,
            CorridaQueryService corridas,
            ErrorConciliacionQueryService errores) {
        this.catalogos = catalogos;
        this.cortes = cortes;
        this.corridas = corridas;
        this.errores = errores;
    }

    /** El estado del corte de un liquidador. El porcentaje de cruce y los recuentos salen de su última corrida. */
    public record TarjetaDeBanco(
            long bancoId,
            Semaforo semaforo,
            long corteId,
            String estadoCorte,
            LocalDate fechaDesde,
            LocalDate fechaHasta,
            Optional<BigDecimal> pctCruce,
            long errores,
            long debiles,
            long sobrantes) {}

    /** Un pendiente del tablero: de qué tipo, de qué corte y cuántos. */
    public record TrabajoPendiente(String tipo, long bancoId, long corteId, long cantidad) {}

    public record Tablero(List<TarjetaDeBanco> tarjetas, List<TrabajoPendiente> trabajoPendiente) {}

    /**
     * @param semana un día de la semana que se consulta; sin él, el corte más reciente de cada liquidador
     * @return una tarjeta por liquidador con corte en esa semana, las más urgentes primero
     */
    @Transactional(readOnly = true)
    public Tablero tablero(Optional<LocalDate> semana) {
        List<TarjetaDeBanco> tarjetas = catalogos.bancos().stream()
                .flatMap(banco -> corteDeLaSemana(banco.id(), semana).stream())
                .map(this::tarjeta)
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

    private TarjetaDeBanco tarjeta(CorteDeBanco corte) {
        Optional<UltimaCorrida> completada = corridas.ultimaCompletada(corte.id());
        Optional<ResultadosDeCorrida> resultados =
                completada.flatMap(corrida -> corridas.detalle(corrida.id())).flatMap(DetalleDeCorrida::resultados);
        long abiertos = errores.abiertosDelCorte(corte.id());
        Semaforo semaforo = Semaforo.de(
                corridas.ultimaDelCorte(corte.id()).map(UltimaDelCorte::estado),
                completada.map(UltimaCorrida::cuadra),
                abiertos);
        return new TarjetaDeBanco(
                corte.bancoId(),
                semaforo,
                corte.id(),
                corte.estado(),
                corte.fechaDesde(),
                corte.fechaHasta(),
                resultados.flatMap(r -> PorcentajeDeCruce.de(
                        r.conteo(TerminoDeControl.CONCILIADAS.clave()), r.conteo(ResultadosDeCorrida.TOTAL))),
                abiertos,
                resultados
                        .map(r -> r.conteo(TerminoDeControl.PROPUESTAS_DEBILES.clave()))
                        .orElse(0L),
                resultados
                        .map(r -> r.conteo(TerminoDeControl.SOBRANTES.clave()))
                        .orElse(0L));
    }

    /** Los errores por corregir y los cruces débiles por confirmar de cada tarjeta, en el mismo orden. */
    private static List<TrabajoPendiente> pendientes(List<TarjetaDeBanco> tarjetas) {
        List<TrabajoPendiente> pendientes = new ArrayList<>();
        for (TarjetaDeBanco tarjeta : tarjetas) {
            if (tarjeta.errores() > 0) {
                pendientes.add(new TrabajoPendiente(ERRORES, tarjeta.bancoId(), tarjeta.corteId(), tarjeta.errores()));
            }
            if (tarjeta.debiles() > 0) {
                pendientes.add(new TrabajoPendiente(DEBILES, tarjeta.bancoId(), tarjeta.corteId(), tarjeta.debiles()));
            }
        }
        return List.copyOf(pendientes);
    }
}
