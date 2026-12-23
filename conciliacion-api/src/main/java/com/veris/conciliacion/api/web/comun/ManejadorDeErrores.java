package com.veris.conciliacion.api.web.comun;

import com.veris.conciliacion.batch.aplicacion.comun.RestriccionDelModelo;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaEnCurso;
import com.veris.conciliacion.batch.aplicacion.corrida.LanzamientoNoValido;
import com.veris.conciliacion.batch.aplicacion.cruce.CruceNoValido;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorNoTratable;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaNoValido;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionNoValida;
import com.veris.conciliacion.batch.aplicacion.ingesta.ArchivoNoAnulable;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.parametros.ReglasNoComparables;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioNoEncontrado;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioPropio;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioRepetido;
import com.veris.conciliacion.core.comun.TransicionInvalida;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Traduce cada error al modelo aprobado (RFC 9457; {@code API_ERROR_MODEL.md}), con su código del catálogo. */
@RestControllerAdvice
public class ManejadorDeErrores {

    private static final Logger LOG = LoggerFactory.getLogger(ManejadorDeErrores.class);
    private static final String PETICION_INVALIDA = "PETICION_INVALIDA";
    private static final String TRANSICION_INVALIDA = "TRANSICION_INVALIDA";

    private final EscritorDeProblemas problemas;

    public ManejadorDeErrores(EscritorDeProblemas problemas) {
        this.problemas = problemas;
    }

    @ExceptionHandler(ErrorDeLaApi.class)
    public ResponseEntity<Problema> deLaApi(ErrorDeLaApi error) {
        return responder(error.status(), error.codigo(), error.getMessage(), error.detalles());
    }

    @ExceptionHandler({ArchivoNoAnulable.class, TransicionInvalida.class})
    public ResponseEntity<Problema> transicion(RuntimeException error) {
        return responder(409, TRANSICION_INVALIDA, error.getMessage(), List.of());
    }

    @ExceptionHandler(CorridaEnCurso.class)
    public ResponseEntity<Problema> corridaEnCurso(CorridaEnCurso error) {
        return responder(409, "CORRIDA_EN_CURSO", error.getMessage(), List.of());
    }

    /** Otra carga del reporte de BC no ha terminado: la subida no registró nada (HV-09; AP-358; contrato 0.30.0). */
    @ExceptionHandler(IngestaService.CargaEnCurso.class)
    public ResponseEntity<Problema> cargaEnCurso(IngestaService.CargaEnCurso error) {
        return responder(409, "CARGA_EN_CURSO", error.getMessage(), List.of());
    }

    @ExceptionHandler(LanzamientoNoValido.class)
    public ResponseEntity<Problema> lanzamiento(LanzamientoNoValido error) {
        return switch (error.motivo()) {
            case BANCO_DESCONOCIDO, CORTE_DE_OTRO_BANCO ->
                responder(400, PETICION_INVALIDA, error.getMessage(), List.of());
            case CORTE_NO_ABIERTO -> responder(409, "PERIODO_CERRADO", error.getMessage(), List.of());
            case SIN_PACK, SIN_INSUMOS, INSUMO_CON_OTRO_PACK, SIN_REPORTE_ERP, SIN_CONCILIACION_PREVIA ->
                responder(409, TRANSICION_INVALIDA, error.getMessage(), List.of());
            // El contrato documenta un 422 sin código para el reproceso sin errores abiertos (OPA-029)
            case SIN_ERRORES_ABIERTOS -> responder(422, "SIN_ERRORES_ABIERTOS", error.getMessage(), List.of());
            // El proceso en tres etapas (contrato 0.20.0-borrador; AP-293)
            case CORTE_SIN_PREPARAR -> responder(422, "CORTE_SIN_PREPARAR", error.getMessage(), List.of());
            case BANCO_PENDIENTE -> responder(422, "BANCO_PENDIENTE", error.getMessage(), List.of());
        };
    }

    @ExceptionHandler(EstadoDeCuentaNoValido.class)
    public ResponseEntity<Problema> estadoDeCuenta(EstadoDeCuentaNoValido error) {
        return switch (error.motivo()) {
            case CORTE_CERRADO -> responder(409, "PERIODO_CERRADO", error.getMessage(), List.of());
            case SIN_ESTADO_DE_CUENTA, CRUCE_NO_PROPUESTO, SIN_VARIAS_ACREDITACIONES ->
                responder(409, TRANSICION_INVALIDA, error.getMessage(), List.of());
            case JUSTIFICACION_OBLIGATORIA ->
                responder(422, "JUSTIFICACION_OBLIGATORIA", error.getMessage(), List.of());
            // Decidir el pago entre varias acreditaciones (OPA-085; AP-296)
            case ACREDITACION_NO_VALIDA -> responder(422, "ACREDITACION_NO_VALIDA", error.getMessage(), List.of());
            case MOTIVO_OBLIGATORIO -> responder(422, "MOTIVO_OBLIGATORIO", error.getMessage(), List.of());
            // Confirmar en bloque las que cuadran (OPA-087; AP-372)
            case DECLARACION_OBLIGATORIA -> responder(422, "DECLARACION_OBLIGATORIA", error.getMessage(), List.of());
        };
    }

    @ExceptionHandler(CruceNoValido.class)
    public ResponseEntity<Problema> cruce(CruceNoValido error) {
        return switch (error.motivo()) {
            case CORTE_CERRADO -> responder(409, "PERIODO_CERRADO", error.getMessage(), List.of());
            case CRUCE_NO_PROPUESTO, CANDIDATA_OCUPADA ->
                responder(409, TRANSICION_INVALIDA, error.getMessage(), List.of());
            case CANDIDATA_NO_VALIDA -> responder(400, PETICION_INVALIDA, error.getMessage(), List.of());
            case LOTE_CON_CANDIDATOS_ALTERNOS ->
                responder(422, "LOTE_CON_CANDIDATOS_ALTERNOS", error.getMessage(), List.of());
        };
    }

    @ExceptionHandler(ReglasNoComparables.class)
    public ResponseEntity<Problema> reglasNoComparables(ReglasNoComparables error) {
        return responder(400, "PETICION_INVALIDA", error.getMessage(), List.of());
    }

    /** Las cuentas propias (DEC-075; contrato 0.39.0-borrador). */
    @ExceptionHandler(UsuarioRepetido.class)
    public ResponseEntity<Problema> usuarioRepetido(UsuarioRepetido error) {
        return responder(409, "USUARIO_REPETIDO", error.getMessage(), List.of());
    }

    @ExceptionHandler(UsuarioPropio.class)
    public ResponseEntity<Problema> usuarioPropio(UsuarioPropio error) {
        return responder(409, "USUARIO_PROPIO", error.getMessage(), List.of());
    }

    @ExceptionHandler(UsuarioNoEncontrado.class)
    public ResponseEntity<Problema> usuarioNoEncontrado(UsuarioNoEncontrado error) {
        return responder(404, "RECURSO_NO_ENCONTRADO", "El usuario no existe", List.of());
    }

    @ExceptionHandler(ErrorNoTratable.class)
    public ResponseEntity<Problema> errorNoTratable(ErrorNoTratable error) {
        return responder(409, TRANSICION_INVALIDA, error.getMessage(), List.of());
    }

    @ExceptionHandler(ExportacionNoValida.class)
    public ResponseEntity<Problema> exportacion(ExportacionNoValida error) {
        return switch (error.motivo()) {
            case CORTE_INEXISTENTE, EXPORTACION_INEXISTENTE ->
                responder(404, "RECURSO_NO_ENCONTRADO", error.getMessage(), List.of());
            case PLANTILLA_NO_SOPORTADA -> responder(400, PETICION_INVALIDA, error.getMessage(), List.of());
            case CORTE_NO_ABIERTO -> responder(409, "PERIODO_CERRADO", error.getMessage(), List.of());
            case CORRIDA_EN_CURSO -> responder(409, "CORRIDA_EN_CURSO", error.getMessage(), List.of());
            case SIN_PACK, SIN_CORRIDA_COMPLETADA, CRUCES_POR_CONFIRMAR ->
                responder(409, TRANSICION_INVALIDA, error.getMessage(), List.of());
            case ERRORES_ABIERTOS -> responder(409, "ERRORES_ABIERTOS", error.getMessage(), List.of());
            case NADA_POR_EXPORTAR -> responder(409, "EXPORTACION_VIVA_EXISTENTE", error.getMessage(), List.of());
            case CORRIDA_NO_CUADRA, ARCHIVO_NO_VALIDO ->
                responder(422, "VALIDACION_CSV_FALLIDA", error.getMessage(), List.of());
            case TRANSICION_NO_PERMITIDA -> responder(409, TRANSICION_INVALIDA, error.getMessage(), List.of());
            case BANCO_PENDIENTE -> responder(409, "BANCO_PENDIENTE", error.getMessage(), List.of());
        };
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Problema> noValida(MethodArgumentNotValidException error) {
        List<Problema.Detalle> detalles = error.getBindingResult().getFieldErrors().stream()
                .map(campo -> new Problema.Detalle(campo.getField(), campo.getDefaultMessage()))
                .toList();
        return responder(400, PETICION_INVALIDA, "La petición no es válida", detalles);
    }

    @ExceptionHandler({
        HttpMessageNotReadableException.class,
        MissingServletRequestParameterException.class,
        MissingServletRequestPartException.class,
        MethodArgumentTypeMismatchException.class,
        HandlerMethodValidationException.class
    })
    public ResponseEntity<Problema> malFormada(Exception error) {
        return responder(400, PETICION_INVALIDA, "La petición está mal formada o le falta un dato", List.of());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Problema> demasiadoGrande(MaxUploadSizeExceededException error) {
        return responder(413, "ARCHIVO_DEMASIADO_GRANDE", "El archivo supera el tamaño máximo admitido", List.of());
    }

    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<Problema> multipart(MultipartException error) {
        return responder(400, PETICION_INVALIDA, "El archivo no llegó completo o la petición no es válida", List.of());
    }

    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public ResponseEntity<Problema> sinRecurso(Exception error) {
        return responder(404, "RECURSO_NO_ENCONTRADO", "El recurso no existe", List.of());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Problema> metodo(HttpRequestMethodNotSupportedException error) {
        return responder(405, PETICION_INVALIDA, "La operación no admite ese método", List.of());
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<Problema> tipoDeContenido(HttpMediaTypeNotSupportedException error) {
        return responder(415, PETICION_INVALIDA, "La operación no admite ese tipo de contenido", List.of());
    }

    @ExceptionHandler({DataAccessResourceFailureException.class, TransientDataAccessException.class})
    public ResponseEntity<Problema> sinServicio(Exception error) {
        LOG.error("La base de datos no responde", error);
        return responder(
                503, "SERVICIO_NO_DISPONIBLE", "El servicio no está disponible: inténtelo más tarde", List.of());
    }

    /**
     * Cualquier otro error. Si lo causó una restricción o un trigger del modelo, se traduce por su nombre
     * ({@code ERROR_HANDLING_DESIGN.md §4}); si no, es un error técnico.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Problema> inesperado(Exception error) {
        return RestriccionDelModelo.de(error)
                .map(restriccion -> restriccion(restriccion, error))
                .orElseGet(() -> {
                    LOG.error("Error inesperado", error);
                    return errorInterno();
                });
    }

    /**
     * La traducción de cada fila de {@code ERROR_HANDLING_DESIGN.md §4}, solo con códigos del contrato: donde la fila no
     * tiene código propio, el genérico del 409. Lo que es un defecto responde como error técnico, con su traza.
     */
    private ResponseEntity<Problema> restriccion(RestriccionDelModelo restriccion, Exception error) {
        return switch (restriccion) {
            case CORRIDA_EN_EJECUCION ->
                responder(
                        409,
                        "CORRIDA_EN_CURSO",
                        "Ya hay una corrida en ejecución para ese banco y ese corte",
                        List.of());
            case CORTE_CERRADO ->
                responder(409, "PERIODO_CERRADO", "El corte está cerrado: solo se consulta", List.of());
            // El diseño dice 422 «insumos incompletos», sin código; el contrato de OPA-013 lo documenta como 409
            case CARGA_DEL_REPORTE_NO_VALIDA ->
                responder(
                        409,
                        TRANSICION_INVALIDA,
                        "La carga del reporte de cuentas por cobrar no está procesada: cárguelo de nuevo",
                        List.of());
            case CAMBIO_NO_PERMITIDO ->
                responder(409, TRANSICION_INVALIDA, "El estado actual no admite ese cambio", List.of());
            case CRUCE_VIVO ->
                responder(
                        409,
                        TRANSICION_INVALIDA,
                        "El vale o la cuenta por cobrar ya tienen un cruce vigente: vuelva a cargar la lista",
                        List.of());
            case SOBRANTE_VIVO -> responder(409, TRANSICION_INVALIDA, "El vale ya es un sobrante", List.of());
            case EXPORTACION_VIVA ->
                responder(
                        409,
                        "EXPORTACION_VIVA_EXISTENTE",
                        "Otro archivo para el ERP vigente ya incluye alguno de estos registros",
                        List.of());
            // El diseño dice 422 sin código propio (ni PAP-09 ni PAP-13 lo cubren): el genérico del 409
            case VIGENCIA_SOLAPADA ->
                responder(409, TRANSICION_INVALIDA, "Ya hay una versión publicada con esa vigencia", List.of());
            // Sin código propio hasta PAP-13
            case CORREO_REPETIDO -> responder(409, TRANSICION_INVALIDA, "Ya hay un usuario con ese correo", List.of());
            case DESCARTE_SIN_JUSTIFICACION ->
                deLaApi(ErrorDeLaApi.campoNoValido("justificacion", "El descarte necesita una justificación"));
            case PERMISO_DENEGADO -> {
                LOG.error(
                        "ALERTA: la base de datos negó un permiso a la aplicación (V004): defecto o intento indebido",
                        error);
                yield errorInterno();
            }
            // La ingesta responde la huella repetida como DUPLICADO; si llega hasta aquí, nadie la atendió
            case ARCHIVO_REPETIDO,
                    ERROR_ABIERTO_REPETIDO,
                    LIQUIDACION_REPETIDA,
                    ESTADO_DE_CUENTA_INMUTABLE,
                    CRUCE_BANCARIO_DESCUADRADO -> {
                LOG.error("Defecto: la base de datos rechazó la escritura por {}", restriccion, error);
                yield errorInterno();
            }
        };
    }

    private ResponseEntity<Problema> errorInterno() {
        return responder(500, "ERROR_INTERNO", "Ocurrió un error inesperado", List.of());
    }

    private ResponseEntity<Problema> responder(
            int status, String codigo, String quePaso, List<Problema.Detalle> detalles) {
        return ResponseEntity.status(HttpStatus.valueOf(status))
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problemas.problema(status, codigo, quePaso, null, detalles));
    }
}
