package com.veris.conciliacion.api.web.archivos;

import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.api.web.errores.PaginaResponse;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.AnulacionService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.ArchivoRecibido;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.FiltrosDeArchivos;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.OrdenDeArchivos;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.PaginaDeArchivos;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.core.canonical.Money;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * Los archivos recibidos (SCR-003, SCR-004): la lista con filtros (OPA-007), la descarga del original (OPA-010) y la
 * anulación (OPA-011, provisional hasta Q-65: AP-219).
 */
@RestController
public class ArchivoConsultaController {

    private static final int TAMANO_MAXIMO = 500;
    private static final Map<String, OrdenDeArchivos> ORDENES = Map.of(
            "recibidoAt,desc", OrdenDeArchivos.RECIBIDO_DESC,
            "recibidoAt,asc", OrdenDeArchivos.RECIBIDO_ASC,
            "nombreOriginal,asc", OrdenDeArchivos.NOMBRE_ASC,
            "nombreOriginal,desc", OrdenDeArchivos.NOMBRE_DESC,
            "estado,asc", OrdenDeArchivos.ESTADO_ASC,
            "estado,desc", OrdenDeArchivos.ESTADO_DESC);

    private final IngestaQueryService consultas;
    private final AnulacionService anulacion;
    private final CorridaQueryService corridas;
    private final UsuarioQueryService usuarios;

    public ArchivoConsultaController(
            IngestaQueryService consultas,
            AnulacionService anulacion,
            CorridaQueryService corridas,
            UsuarioQueryService usuarios) {
        this.consultas = consultas;
        this.anulacion = anulacion;
        this.corridas = corridas;
        this.usuarios = usuarios;
    }

    @GetMapping("/api/v1/archivos")
    public PaginaResponse<ArchivoConsultaResponse> lista(
            @RequestParam(name = "bancoId", required = false) Long bancoId,
            @RequestParam(name = "tipo", required = false) String tipo,
            @RequestParam(name = "origen", required = false) String origen,
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "desde", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate desde,
            @RequestParam(name = "hasta", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate hasta,
            @RequestParam(name = "page", defaultValue = "0") int pagina,
            @RequestParam(name = "size", defaultValue = "50") int tamano,
            @RequestParam(name = "sort", defaultValue = "recibidoAt,desc") String orden) {
        if (pagina < 0) {
            throw ErrorDeLaApi.campoNoValido("page", "no puede ser negativa");
        }
        if (tamano < 1 || tamano > TAMANO_MAXIMO) {
            throw ErrorDeLaApi.campoNoValido("size", "debe estar entre 1 y " + TAMANO_MAXIMO);
        }
        OrdenDeArchivos elegido = Optional.ofNullable(ORDENES.get(orden))
                .orElseThrow(() -> ErrorDeLaApi.campoNoValido("sort", "debe ser uno de " + ORDENES.keySet()));
        PaginaDeArchivos resultado = consultas.archivos(
                new FiltrosDeArchivos(
                        Optional.ofNullable(bancoId),
                        Optional.ofNullable(tipo),
                        Optional.ofNullable(origen),
                        Optional.ofNullable(estado),
                        Optional.ofNullable(desde),
                        Optional.ofNullable(hasta)),
                elegido,
                pagina,
                tamano);
        return new PaginaResponse<>(
                respuestas(resultado.contenido()),
                resultado.pagina(),
                resultado.tamano(),
                resultado.totalElementos(),
                resultado.totalPaginas());
    }

    @GetMapping("/api/v1/archivos/{id}/contenido")
    public ResponseEntity<StreamingResponseBody> contenido(@PathVariable("id") long id) {
        ArchivoRecibido archivo = existente(id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(archivo.tamanoBytes())
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(archivo.nombreOriginal(), StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .body(salida -> consultas.copiarContenido(id, salida));
    }

    @PostMapping("/api/v1/archivos/{id}/anular")
    public ArchivoConsultaResponse anular(
            @PathVariable("id") long id,
            @Valid @RequestBody ArchivoAnularRequest peticion,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        existente(id);
        anulacion.anular(id, peticion.motivo().strip(), usuario.id());
        return respuestas(List.of(existente(id))).getFirst();
    }

    private ArchivoRecibido existente(long id) {
        return consultas.archivo(id).orElseThrow(() -> ErrorDeLaApi.noEncontrado("No existe el archivo " + id));
    }

    /** Las corridas y los nombres se piden una vez por página, no por archivo. */
    private List<ArchivoConsultaResponse> respuestas(List<ArchivoRecibido> archivos) {
        Map<Long, List<Long>> usos = corridas.corridasDeArchivos(
                archivos.stream().map(ArchivoRecibido::id).toList());
        Map<Long, String> nombres = usuarios.nombres(
                archivos.stream().map(ArchivoRecibido::cargadoPorId).distinct().toList());
        return archivos.stream()
                .map(archivo -> new ArchivoConsultaResponse(
                        archivo.id(),
                        archivo.bancoId().orElse(null),
                        archivo.bankPackId().orElse(null),
                        archivo.tipo(),
                        archivo.origen(),
                        archivo.descargaRpaId().orElse(null),
                        archivo.nombreOriginal(),
                        archivo.hashSha256(),
                        archivo.tamanoBytes(),
                        archivo.archivoPadreId().orElse(null),
                        archivo.estado(),
                        archivo.errorDetalle().orElse(null),
                        archivo.totalRegistros().orElse(null),
                        archivo.totalMonto().map(Money::toString).orElse(null),
                        archivo.recibidoAt(),
                        archivo.procesadoAt().orElse(null),
                        nombres.get(archivo.cargadoPorId()),
                        usos.getOrDefault(archivo.id(), List.of())))
                .toList();
    }
}
