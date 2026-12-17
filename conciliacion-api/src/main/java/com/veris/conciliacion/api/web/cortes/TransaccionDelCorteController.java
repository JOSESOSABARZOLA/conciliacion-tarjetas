package com.veris.conciliacion.api.web.cortes;

import com.veris.conciliacion.api.web.comun.DescargaDeExcel;
import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.errores.PaginaResponse;
import com.veris.conciliacion.batch.aplicacion.calculo.CalculoQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.FiltrosDeTransacciones;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.OrdenDeTransacciones;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.PaginaDeTransacciones;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.TransaccionDelCorte;
import com.veris.conciliacion.batch.excel.EnPalabras;
import com.veris.conciliacion.batch.excel.LibroDeSalida;
import com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna;
import com.veris.conciliacion.core.canonical.Money;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * El detalle voucher a voucher de un corte (SCR-006, SCR-007): la lista con filtros y páginas (OPA-022) y su
 * exportación a Excel con los mismos filtros (OPA-023). Junta lo de cada dueño: el vale, su comisión y su documento.
 */
@RestController
public class TransaccionDelCorteController {

    private static final int TAMANO_MAXIMO = 500;
    private static final int BUSQUEDA_MAXIMA = 100;
    private static final Map<String, OrdenDeTransacciones> ORDENES = Map.of(
            "voucher,asc", OrdenDeTransacciones.VOUCHER_ASC,
            "voucher,desc", OrdenDeTransacciones.VOUCHER_DESC,
            "lote,asc", OrdenDeTransacciones.LOTE_ASC,
            "lote,desc", OrdenDeTransacciones.LOTE_DESC,
            "liquidacion,asc", OrdenDeTransacciones.LIQUIDACION_ASC,
            "liquidacion,desc", OrdenDeTransacciones.LIQUIDACION_DESC,
            "valorBruto,asc", OrdenDeTransacciones.VALOR_ASC,
            "valorBruto,desc", OrdenDeTransacciones.VALOR_DESC,
            "estado,asc", OrdenDeTransacciones.ESTADO_ASC,
            "estado,desc", OrdenDeTransacciones.ESTADO_DESC);
    private static final List<String> COLUMNAS = List.of(
            "Liquidación", "Vale", "Lote", "Autorización", "Marca", "Valor", "Comisión", "Estado", "Documento del ERP");
    private static final List<TipoDeColumna> TIPOS = List.of(
            TipoDeColumna.TEXTO,
            TipoDeColumna.TEXTO,
            TipoDeColumna.TEXTO,
            TipoDeColumna.TEXTO,
            TipoDeColumna.TEXTO,
            TipoDeColumna.IMPORTE,
            TipoDeColumna.IMPORTE,
            TipoDeColumna.TEXTO,
            TipoDeColumna.TEXTO);

    private final CorteQueryService cortes;
    private final VoucherQueryService vouchers;
    private final CalculoQueryService calculos;
    private final ExportacionQueryService exportaciones;

    public TransaccionDelCorteController(
            CorteQueryService cortes,
            VoucherQueryService vouchers,
            CalculoQueryService calculos,
            ExportacionQueryService exportaciones) {
        this.cortes = cortes;
        this.vouchers = vouchers;
        this.calculos = calculos;
        this.exportaciones = exportaciones;
    }

    @GetMapping("/api/v1/cortes/{id}/transacciones")
    public PaginaResponse<TransaccionResponse> lista(
            @PathVariable("id") long id,
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "marca", required = false) String marca,
            @RequestParam(name = "q", required = false) String texto,
            @RequestParam(name = "page", defaultValue = "0") int pagina,
            @RequestParam(name = "size", defaultValue = "50") int tamano,
            @RequestParam(name = "sort", defaultValue = "voucher,asc") String orden) {
        if (pagina < 0) {
            throw ErrorDeLaApi.campoNoValido("page", "no puede ser negativa");
        }
        if (tamano < 1 || tamano > TAMANO_MAXIMO) {
            throw ErrorDeLaApi.campoNoValido("size", "debe estar entre 1 y " + TAMANO_MAXIMO);
        }
        OrdenDeTransacciones elegido = Optional.ofNullable(ORDENES.get(orden))
                .orElseThrow(() -> ErrorDeLaApi.campoNoValido("sort", "debe ser uno de " + ORDENES.keySet()));
        FiltrosDeTransacciones filtros = filtros(estado, marca, texto);
        existente(id);
        PaginaDeTransacciones resultado = vouchers.delCorte(id, filtros, elegido, pagina, tamano);
        return new PaginaResponse<>(
                respuestas(resultado.contenido()),
                resultado.pagina(),
                resultado.tamano(),
                resultado.totalElementos(),
                resultado.totalPaginas());
    }

    @GetMapping("/api/v1/cortes/{id}/transacciones/export.xlsx")
    public ResponseEntity<StreamingResponseBody> exportar(
            @PathVariable("id") long id,
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "marca", required = false) String marca,
            @RequestParam(name = "q", required = false) String texto) {
        FiltrosDeTransacciones filtros = filtros(estado, marca, texto);
        existente(id);
        List<List<String>> filas = new ArrayList<>();
        for (TransaccionResponse fila : respuestas(vouchers.todasDelCorte(id, filtros))) {
            filas.add(Arrays.asList(
                    fila.liquidacion(),
                    fila.voucher(),
                    fila.lote(),
                    fila.autorizacion(),
                    fila.marca(),
                    fila.valorBruto(),
                    fila.comision(),
                    EnPalabras.estadoDelVale(fila.estado()),
                    fila.numeroDiarioAx()));
        }
        List<LibroDeSalida.Hoja> libro = List.of(
                new LibroDeSalida.Hoja("Vales", COLUMNAS, filas, TIPOS, LibroDeSalida.Presentacion.LISTA_CON_TOTAL));
        return DescargaDeExcel.de("corte-" + id + "-vales.xlsx", salida -> LibroDeSalida.escribir(libro, salida));
    }

    private void existente(long corteId) {
        cortes.porId(corteId).orElseThrow(() -> ErrorDeLaApi.noEncontrado("No existe el corte " + corteId));
    }

    private static FiltrosDeTransacciones filtros(String estado, String marca, String texto) {
        Set<String> estados = new LinkedHashSet<>();
        for (String uno : Optional.ofNullable(estado).orElse("").split(",")) {
            String limpio = uno.strip();
            if (limpio.isEmpty()) {
                continue;
            }
            if (!VoucherQueryService.ESTADOS.contains(limpio)) {
                throw ErrorDeLaApi.campoNoValido("estado", "no existe el estado " + limpio);
            }
            estados.add(limpio);
        }
        Optional<String> buscado = texto(texto);
        if (buscado.map(String::length).orElse(0) > BUSQUEDA_MAXIMA) {
            throw ErrorDeLaApi.campoNoValido("q", "no puede pasar de " + BUSQUEDA_MAXIMA + " caracteres");
        }
        return new FiltrosDeTransacciones(estados, texto(marca), buscado);
    }

    private static Optional<String> texto(String valor) {
        return Optional.ofNullable(valor).map(String::strip).filter(limpio -> !limpio.isEmpty());
    }

    /** La comisión y el documento se piden una vez por página, no por vale. */
    private List<TransaccionResponse> respuestas(List<TransaccionDelCorte> transacciones) {
        List<Long> ids = transacciones.stream().map(TransaccionDelCorte::id).toList();
        Map<Long, Money> comisiones = calculos.comisiones(ids);
        Map<Long, String> documentos = exportaciones.documentosDelErp(ids);
        return transacciones.stream()
                .map(transaccion -> new TransaccionResponse(
                        transaccion.id(),
                        transaccion.liquidacion(),
                        transaccion.voucher(),
                        transaccion.lote(),
                        transaccion.autorizacion(),
                        transaccion.marca(),
                        transaccion.valorBruto().toString(),
                        Optional.ofNullable(comisiones.get(transaccion.id()))
                                .map(Money::toString)
                                .orElse(null),
                        transaccion.estado(),
                        documentos.get(transaccion.id())))
                .toList();
    }
}
