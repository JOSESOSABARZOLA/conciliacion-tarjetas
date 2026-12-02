package com.veris.conciliacion.api.web.historico;

import com.veris.conciliacion.api.web.comun.DescargaDeExcel;
import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.errores.PaginaResponse;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService.BancoDelCatalogo;
import com.veris.conciliacion.batch.aplicacion.historico.HistoricoQueryService;
import com.veris.conciliacion.batch.aplicacion.historico.HistoricoQueryService.Elemento;
import com.veris.conciliacion.batch.aplicacion.historico.HistoricoQueryService.FiltrosDelHistorico;
import com.veris.conciliacion.batch.aplicacion.historico.HistoricoQueryService.PaginaDelHistorico;
import com.veris.conciliacion.batch.excel.LibroDeSalida;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/** El histórico (SCR-016; HU-053): buscarlo y exportarlo a Excel (OPA-050, OPA-051; AP-231). */
@RestController
public class HistoricoController {

    private static final int TAMANO_MAXIMO = 500;
    /** Como en la búsqueda de transacciones del corte (RC-06, AP-245). */
    private static final int BUSQUEDA_MAXIMA = 100;

    private static final String MAS_RECIENTE = "fecha,desc";
    private static final String MAS_ANTIGUO = "fecha,asc";
    private static final List<String> COLUMNAS =
            List.of("Tipo", "Liquidador", "Fecha", "Estado", "Resumen", "Corte", "Depurado");

    private final HistoricoQueryService historico;
    private final CatalogoQueryService catalogos;

    public HistoricoController(HistoricoQueryService historico, CatalogoQueryService catalogos) {
        this.historico = historico;
        this.catalogos = catalogos;
    }

    @GetMapping("/api/v1/historico")
    public PaginaResponse<ElementoDelHistoricoResponse> buscar(
            @RequestParam(name = "bancoId", required = false) Long bancoId,
            @RequestParam(name = "desde", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate desde,
            @RequestParam(name = "hasta", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate hasta,
            @RequestParam(name = "tipo", required = false) String tipo,
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "q", required = false) String texto,
            @RequestParam(name = "page", defaultValue = "0") int pagina,
            @RequestParam(name = "size", defaultValue = "50") int tamano,
            @RequestParam(name = "sort", defaultValue = MAS_RECIENTE) String orden) {
        if (tamano > TAMANO_MAXIMO) {
            throw new ErrorDeLaApi(400, "PAGINA_DEMASIADO_GRANDE", "Una página tiene como máximo " + TAMANO_MAXIMO);
        }
        if (pagina < 0 || tamano < 1) {
            throw ErrorDeLaApi.campoNoValido(pagina < 0 ? "page" : "size", "debe ser positivo");
        }
        PaginaDelHistorico resultado = historico.buscar(
                filtros(bancoId, desde, hasta, tipo, estado, texto), ascendente(orden), pagina, tamano);
        return new PaginaResponse<>(
                resultado.contenido().stream()
                        .map(HistoricoController::respuesta)
                        .toList(),
                resultado.pagina(),
                resultado.tamano(),
                resultado.totalElementos(),
                resultado.totalPaginas());
    }

    @GetMapping("/api/v1/historico/export.xlsx")
    public ResponseEntity<StreamingResponseBody> exportar(
            @RequestParam(name = "bancoId", required = false) Long bancoId,
            @RequestParam(name = "desde", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate desde,
            @RequestParam(name = "hasta", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate hasta,
            @RequestParam(name = "tipo", required = false) String tipo,
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "q", required = false) String texto,
            @RequestParam(name = "sort", defaultValue = MAS_RECIENTE) String orden) {
        List<Elemento> elementos =
                historico.paraExcel(filtros(bancoId, desde, hasta, tipo, estado, texto), ascendente(orden));
        Map<Long, String> bancos =
                catalogos.bancos().stream().collect(Collectors.toMap(BancoDelCatalogo::id, BancoDelCatalogo::nombre));
        List<List<String>> filas = elementos.stream()
                .map(elemento -> Arrays.asList(
                        elemento.tipo(),
                        elemento.bancoId().map(bancos::get).orElse(null),
                        elemento.fecha().map(LocalDate::toString).orElse(null),
                        elemento.estado(),
                        elemento.resumen(),
                        elemento.corteId().map(String::valueOf).orElse(null),
                        null))
                .toList();
        List<LibroDeSalida.Hoja> libro = List.of(new LibroDeSalida.Hoja("Histórico", COLUMNAS, filas));
        return DescargaDeExcel.de("historico.xlsx", salida -> LibroDeSalida.escribir(libro, salida));
    }

    private static FiltrosDelHistorico filtros(
            Long bancoId, LocalDate desde, LocalDate hasta, String tipo, String estado, String texto) {
        if (tipo != null && !HistoricoQueryService.TIPOS.contains(tipo)) {
            throw ErrorDeLaApi.campoNoValido("tipo", "debe ser uno de " + HistoricoQueryService.TIPOS);
        }
        if (desde != null && hasta != null && desde.isAfter(hasta)) {
            throw ErrorDeLaApi.campoNoValido("desde", "no puede ser posterior a hasta");
        }
        String buscado = vacioANulo(texto);
        if (buscado != null && buscado.length() > BUSQUEDA_MAXIMA) {
            throw ErrorDeLaApi.campoNoValido("q", "no puede pasar de " + BUSQUEDA_MAXIMA + " caracteres");
        }
        return new FiltrosDelHistorico(bancoId, desde, hasta, tipo, vacioANulo(estado), buscado);
    }

    private static boolean ascendente(String orden) {
        if (MAS_RECIENTE.equals(orden)) {
            return false;
        }
        if (MAS_ANTIGUO.equals(orden)) {
            return true;
        }
        throw new ErrorDeLaApi(
                400, "ORDEN_NO_PERMITIDO", "El histórico se ordena solo por fecha: fecha,desc o fecha,asc");
    }

    private static String vacioANulo(String texto) {
        return texto == null || texto.isBlank() ? null : texto.strip();
    }

    private static ElementoDelHistoricoResponse respuesta(Elemento elemento) {
        return new ElementoDelHistoricoResponse(
                elemento.tipo(),
                elemento.id(),
                elemento.bancoId().orElse(null),
                elemento.corteId().orElse(null),
                elemento.fecha().orElse(null),
                elemento.estado(),
                elemento.resumen(),
                null);
    }
}
