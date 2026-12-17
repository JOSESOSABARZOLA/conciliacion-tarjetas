package com.veris.conciliacion.api.web.archivos;

import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.EntradaArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.EstadoArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.ResumenDelArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.OrigenArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.ResultadoRecepcion;
import com.veris.conciliacion.batch.aplicacion.ingesta.TipoInsumo;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * La carga manual de un archivo (OPA-006; HU-003): se recibe, se valida en la misma petición y, si es el reporte de
 * cuentas por cobrar del ERP, se carga (AP-192). Un repetido o un rechazado responden 200 con su resultado. Un reporte
 * del ERP se sube entero con el candado de su carga: si otra carga no ha terminado, responde 409 sin registrar nada
 * (HV-09; AP-358).
 */
@RestController
public class ArchivoController {

    private static final String NOMBRE_POR_OMISION = "archivo";

    private final IngestaService ingesta;
    private final IngestaQueryService consultas;
    private final CatalogoQueryService catalogos;

    public ArchivoController(IngestaService ingesta, IngestaQueryService consultas, CatalogoQueryService catalogos) {
        this.ingesta = ingesta;
        this.consultas = consultas;
        this.catalogos = catalogos;
    }

    @PostMapping(path = "/api/v1/archivos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Object> cargar(
            @RequestPart("archivo") MultipartFile archivo,
            @RequestParam("tipo") String tipo,
            @RequestParam(name = "bancoId", required = false) Long bancoId,
            @RequestParam(name = "proceso", required = false) String proceso,
            @AuthenticationPrincipal UsuarioAutenticado usuario)
            throws IOException {
        TipoInsumo tipoInsumo = tipo(tipo);
        String banco = banco(tipoInsumo, bancoId);
        Optional<UUID> delProceso = proceso(tipoInsumo, proceso);
        String nombre = nombre(archivo.getOriginalFilename());
        EntradaSinContenido entrada = new EntradaSinContenido(nombre, tipoInsumo, banco, usuario.id(), delProceso);
        if (tipoInsumo == TipoInsumo.PARTIDAS_ABIERTAS_ERP) {
            return ingesta.conLaCargaDelReporte(() -> subir(archivo, entrada));
        }
        return subir(archivo, entrada);
    }

    /** Lo que se recibe con el archivo. */
    private record EntradaSinContenido(
            String nombre, TipoInsumo tipo, String banco, long usuarioId, Optional<UUID> proceso) {}

    private ResponseEntity<Object> subir(MultipartFile archivo, EntradaSinContenido entrada) {
        String nombre = entrada.nombre();
        TipoInsumo tipoInsumo = entrada.tipo();
        ResultadoRecepcion resultado;
        try (InputStream contenido = archivo.getInputStream()) {
            resultado = ingesta.recibir(new EntradaArchivo(
                    nombre,
                    OrigenArchivo.CARGA_MANUAL,
                    tipoInsumo,
                    entrada.banco(),
                    entrada.usuarioId(),
                    contenido,
                    entrada.proceso()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return switch (resultado) {
            case ResultadoRecepcion.Recibido recibido -> procesar(recibido.archivoId(), tipoInsumo, nombre);
            case ResultadoRecepcion.Duplicado duplicado ->
                ResponseEntity.ok(ArchivoResultadoResponse.duplicado(duplicado.originalId(), duplicado.recibidoAt()));
            case ResultadoRecepcion.DemasiadoGrande grande ->
                throw new ErrorDeLaApi(
                        413,
                        "ARCHIVO_DEMASIADO_GRANDE",
                        "El archivo supera el tamaño máximo de " + grande.limiteBytes() + " bytes");
            case ResultadoRecepcion.NoGuardado noGuardado ->
                throw new ErrorDeLaApi(
                        503, "SERVICIO_NO_DISPONIBLE", "No se pudo guardar el archivo: " + noGuardado.motivo());
            case ResultadoRecepcion.NoRecibido noRecibido ->
                throw new ErrorDeLaApi(400, "PETICION_INVALIDA", noRecibido.motivo());
        };
    }

    private ResponseEntity<Object> procesar(long archivoId, TipoInsumo tipo, String nombre) {
        EstadoArchivo estado = ingesta.validar(archivoId);
        if (estado == EstadoArchivo.VALIDADO && tipo == TipoInsumo.PARTIDAS_ABIERTAS_ERP) {
            ingesta.cargarReporteErp(archivoId);
        }
        if (estado == EstadoArchivo.VALIDADO && tipo == TipoInsumo.ESTADO_CUENTA) {
            ingesta.cargarEstadoCuenta(archivoId);
        }
        ResumenDelArchivo resumen = consultas.resumen(archivoId).orElseThrow();
        // Un ZIP se acepta con uno solo de sus archivos válido: los rechazados se dicen aquí, no solo en su detalle
        // (AP-407)
        List<ArchivoRechazadoResponse> rechazados =
                ArchivoRechazadoResponse.de(consultas.rechazadosDeLaEntrega(archivoId));
        if (EstadoArchivo.RECHAZADO.name().equals(resumen.estado())) {
            return ResponseEntity.ok(ArchivoResultadoResponse.rechazado(nombre, resumen.errorDetalle(), rechazados));
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ArchivoResponse(
                        resumen.id(),
                        resumen.estado(),
                        resumen.totalRegistros(),
                        resumen.totalMonto().toString(),
                        rechazados));
    }

    /**
     * El proceso de carga: las liquidaciones subidas juntas, para una sola corrida (AP-369). Lo genera quien las sube, y
     * solo lo lleva una liquidación.
     */
    private static Optional<UUID> proceso(TipoInsumo tipo, String proceso) {
        if (proceso == null || proceso.isBlank()) {
            return Optional.empty();
        }
        if (tipo != TipoInsumo.LIQUIDACION) {
            throw ErrorDeLaApi.campoNoValido("proceso", "solo lo lleva una liquidación (AP-369)");
        }
        try {
            return Optional.of(UUID.fromString(proceso.strip()));
        } catch (IllegalArgumentException e) {
            throw ErrorDeLaApi.campoNoValido("proceso", "debe ser un UUID (AP-369)");
        }
    }

    private static TipoInsumo tipo(String tipo) {
        return Arrays.stream(TipoInsumo.values())
                .filter(valor -> valor.name().equals(tipo))
                .findFirst()
                .orElseThrow(() ->
                        ErrorDeLaApi.campoNoValido("tipo", "debe ser uno de " + Arrays.toString(TipoInsumo.values())));
    }

    /**
     * El reporte del ERP no es de un banco; el resto necesita su banco (AP-192, cambio 2 del contrato), y el estado de
     * cuenta, el banco receptor (AP-226).
     */
    private String banco(TipoInsumo tipo, Long bancoId) {
        if (!tipo.llevaBanco()) {
            return null;
        }
        if (bancoId == null) {
            throw ErrorDeLaApi.campoNoValido("bancoId", "es obligatorio para el tipo " + tipo);
        }
        return catalogos
                .codigoDeBanco(bancoId)
                .orElseThrow(() -> ErrorDeLaApi.campoNoValido("bancoId", "no existe el banco " + bancoId));
    }

    /** El nombre sin ruta: el navegador puede mandar la ruta completa, y un nombre nunca es una ruta (DEC-014). */
    private static String nombre(String original) {
        if (original == null || original.isBlank()) {
            return NOMBRE_POR_OMISION;
        }
        String nombre = original.substring(Math.max(original.lastIndexOf('/'), original.lastIndexOf('\\')) + 1);
        return nombre.isBlank() ? NOMBRE_POR_OMISION : nombre;
    }
}
