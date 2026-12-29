package com.veris.conciliacion.api.web.tablero;

import com.veris.conciliacion.batch.aplicacion.tablero.TableroQueryService;
import com.veris.conciliacion.batch.aplicacion.tablero.TableroQueryService.EstadoDeCuentaDeLaTarjeta;
import com.veris.conciliacion.batch.aplicacion.tablero.TableroQueryService.Tablero;
import com.veris.conciliacion.batch.aplicacion.tablero.TableroQueryService.TarjetaDeBanco;
import com.veris.conciliacion.batch.aplicacion.tablero.TableroQueryService.TrabajoPendiente;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.FechasDeLosVales;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** El tablero por banco (OPA-004, SCR-002): la página de inicio del panel. Lo consultan los cuatro roles. */
@RestController
public class TableroController {

    private final TableroQueryService tablero;
    private final VoucherQueryService vouchers;

    public TableroController(TableroQueryService tablero, VoucherQueryService vouchers) {
        this.tablero = tablero;
        this.vouchers = vouchers;
    }

    @GetMapping("/api/v1/dashboard")
    public TableroResponse tablero(
            @RequestParam(name = "semana", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate semana) {
        Tablero consulta = tablero.tablero(Optional.ofNullable(semana));
        Map<Long, FechasDeLosVales> vales = vouchers.fechasPorCorte(
                consulta.tarjetas().stream().map(TarjetaDeBanco::corteId).toList());
        return new TableroResponse(
                List.of(),
                consulta.tarjetas().stream()
                        .map(tarjeta -> tarjeta(tarjeta, Optional.ofNullable(vales.get(tarjeta.corteId()))))
                        .toList(),
                consulta.trabajoPendiente().stream()
                        .map(TableroController::pendiente)
                        .toList());
    }

    private static TableroResponse.Tarjeta tarjeta(TarjetaDeBanco tarjeta, Optional<FechasDeLosVales> vales) {
        return new TableroResponse.Tarjeta(
                tarjeta.bancoId(),
                tarjeta.semaforo().name(),
                tarjeta.causaSemaforo().map(Enum::name).orElse(null),
                tarjeta.estadoCorte(),
                tarjeta.fechaDesde(),
                tarjeta.fechaHasta(),
                vales.map(FechasDeLosVales::desde).orElse(null),
                vales.map(FechasDeLosVales::hasta).orElse(null),
                tarjeta.corteId(),
                tarjeta.pctCruce().map(BigDecimal::toPlainString).orElse(null),
                tarjeta.errores(),
                tarjeta.debiles(),
                tarjeta.sobrantes(),
                null,
                tarjeta.estadoCuenta().map(TableroController::estadoCuenta).orElse(null));
    }

    private static TableroResponse.EstadoDeCuenta estadoCuenta(EstadoDeCuentaDeLaTarjeta cuenta) {
        return new TableroResponse.EstadoDeCuenta(
                cuenta.liquidaciones(),
                cuenta.conciliadas(),
                new TableroResponse.Semaforo(cuenta.verde(), cuenta.amarillo(), cuenta.rojo(), cuenta.gris()));
    }

    private static TableroResponse.Pendiente pendiente(TrabajoPendiente pendiente) {
        return new TableroResponse.Pendiente(
                pendiente.tipo(), pendiente.bancoId(), pendiente.corteId(), pendiente.cantidad());
    }
}
