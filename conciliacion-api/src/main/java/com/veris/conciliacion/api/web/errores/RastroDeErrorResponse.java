package com.veris.conciliacion.api.web.errores;

import com.veris.conciliacion.batch.aplicacion.errores.RastroDeErrorQueryService;
import com.veris.conciliacion.batch.aplicacion.errores.RastroDeErrorQueryService.Archivo;
import com.veris.conciliacion.batch.aplicacion.errores.RastroDeErrorQueryService.CuentaPorCobrar;
import com.veris.conciliacion.batch.aplicacion.errores.RastroDeErrorQueryService.Hecho;
import com.veris.conciliacion.batch.aplicacion.errores.RastroDeErrorQueryService.Rastro;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** El rastro de un error ({@code RastroDeError} del contrato 0.15.0-borrador; OPA-081; AP-276). */
public record RastroDeErrorResponse(
        ErrorDelRastro error,
        OrigenDelVale origen,
        BusquedaDelMotor busqueda,
        ComparacionConAx comparacion,
        List<CuentaPorCobrarDelRastro> candidatas,
        List<CuentaPorCobrarDelRastro> parecidas,
        List<HechoDelRastro> historia) {

    public record ErrorDelRastro(
            long errorId,
            String estado,
            String motivo,
            String etiqueta,
            String quePaso,
            String queHacer,
            OffsetDateTime abiertoAt,
            Long corridaId,
            int intentosReproceso) {}

    public record ArchivoDelRastro(long archivoId, String nombre, OffsetDateTime recibidoAt, String origen) {}

    public record Columna(String columna, String campo, String valor) {}

    public record OrigenDelVale(
            long transaccionId,
            ArchivoDelRastro archivo,
            ArchivoDelRastro entrega,
            Integer fila,
            String liquidacion,
            List<Columna> recibido) {}

    public record Nivel(String nivel, List<String> llaves, boolean conConfirmacion) {}

    public record BusquedaDelMotor(
            Long corridaId, String packVersion, ArchivoDelRastro reporteAx, List<Nivel> niveles) {}

    public record CuentaPorCobrarDelRastro(
            long partidaId,
            String asiento,
            String lote,
            String voucher,
            String autorizacion,
            LocalDate fecha,
            String valor,
            String perfil,
            List<String> noCoinciden,
            boolean cruzadaConOtroVale) {}

    /** El vale junto a las cuentas por cobrar que explican su causa (AP-405). */
    public record ComparacionConAx(String causa, DatosDelVale vale, List<CuentaPorCobrarDelRastro> cuentas) {}

    public record DatosDelVale(String lote, String voucher, String autorizacion, LocalDate fecha, String valor) {}

    public record HechoDelRastro(OffsetDateTime fecha, String quien, String accion, String detalle) {}

    static RastroDeErrorResponse de(Rastro rastro) {
        var error = rastro.error();
        var origen = rastro.origen();
        var busqueda = rastro.busqueda();
        return new RastroDeErrorResponse(
                new ErrorDelRastro(
                        error.errorId(),
                        error.estado(),
                        error.motivo(),
                        error.etiqueta(),
                        error.quePaso(),
                        error.queHacer(),
                        error.abiertoAt(),
                        error.corridaId().orElse(null),
                        error.intentosReproceso()),
                origen(origen),
                new BusquedaDelMotor(
                        busqueda.corridaId().orElse(null),
                        busqueda.packVersion().orElse(null),
                        busqueda.reporteAx().map(RastroDeErrorResponse::archivo).orElse(null),
                        busqueda.niveles().stream()
                                .map(nivel -> new Nivel(nivel.nivel(), nivel.llaves(), nivel.conConfirmacion()))
                                .toList()),
                rastro.comparacion().map(RastroDeErrorResponse::comparacion).orElse(null),
                rastro.candidatas().stream().map(RastroDeErrorResponse::cuenta).toList(),
                rastro.parecidas().stream().map(RastroDeErrorResponse::cuenta).toList(),
                rastro.historia().stream().map(RastroDeErrorResponse::hecho).toList());
    }

    private static ComparacionConAx comparacion(RastroDeErrorQueryService.ComparacionConAx comparacion) {
        return new ComparacionConAx(
                comparacion.causa(),
                new DatosDelVale(
                        comparacion.lote(),
                        comparacion.voucher(),
                        comparacion.autorizacion(),
                        comparacion.fecha(),
                        comparacion.valor().toString()),
                comparacion.cuentas().stream()
                        .map(RastroDeErrorResponse::cuenta)
                        .toList());
    }

    /** De dónde viene un vale; también en su detalle (OPA-086). */
    public static OrigenDelVale origen(RastroDeErrorQueryService.OrigenDelVale origen) {
        return new OrigenDelVale(
                origen.transaccionId(),
                archivo(origen.archivo()),
                origen.entrega().map(RastroDeErrorResponse::archivo).orElse(null),
                origen.fila().orElse(null),
                origen.liquidacion(),
                origen.recibido().stream()
                        .map(columna ->
                                new Columna(columna.columna(), columna.campo().orElse(null), columna.valor()))
                        .toList());
    }

    /** Algo que pasó con un error o con un vale; también en el detalle del vale (OPA-086). */
    public static HechoDelRastro hecho(Hecho hecho) {
        return new HechoDelRastro(
                hecho.fecha(),
                hecho.quien().orElse(null),
                hecho.accion(),
                hecho.detalle().orElse(null));
    }

    private static ArchivoDelRastro archivo(Archivo archivo) {
        return new ArchivoDelRastro(archivo.archivoId(), archivo.nombre(), archivo.recibidoAt(), archivo.origen());
    }

    private static CuentaPorCobrarDelRastro cuenta(CuentaPorCobrar cuenta) {
        return new CuentaPorCobrarDelRastro(
                cuenta.partidaId(),
                cuenta.asiento(),
                cuenta.lote(),
                cuenta.voucher(),
                cuenta.autorizacion(),
                cuenta.fecha(),
                cuenta.valor().toString(),
                cuenta.perfil(),
                cuenta.noCoinciden(),
                cuenta.cruzadaConOtroVale());
    }
}
