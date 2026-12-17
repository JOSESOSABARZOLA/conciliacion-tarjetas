package com.veris.conciliacion.api.web.corridas;

import com.veris.conciliacion.api.web.comun.DescargaDeExcel;
import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.api.web.errores.PaginaResponse;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.ColaDeCorridas;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.CorridaResumida;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.DetalleDeCorrida;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.FiltrosDeCorridas;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.PaginaDeCorridas;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.ProgresoDeCorrida;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.ResultadosDeCorrida;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.excel.EnPalabras;
import com.veris.conciliacion.batch.excel.LibroDeSalida;
import com.veris.conciliacion.batch.excel.LibroDeSalida.Presentacion;
import com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.control.TerminoDeControl;
import com.veris.conciliacion.core.puertos.Reloj;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/** Lanzar una corrida y consultarla (OPA-013, OPA-014; HU-019, HU-024, HU-026). */
@RestController
public class CorridaController {

    private static final String EN_EJECUCION = "EN_EJECUCION";
    private static final int TAMANO_MAXIMO = 500;
    private static final Set<String> ORDENES = Set.of("iniciadaAt,desc", "iniciadaAt,asc");
    private static final DateTimeFormatter FECHA_Y_HORA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String NINGUNO = "—";

    private final CorridaService corridas;
    private final CorridaQueryService consultas;
    private final CatalogoQueryService catalogos;
    private final CorteQueryService cortes;

    public CorridaController(
            CorridaService corridas,
            CorridaQueryService consultas,
            CatalogoQueryService catalogos,
            CorteQueryService cortes) {
        this.corridas = corridas;
        this.consultas = consultas;
        this.catalogos = catalogos;
        this.cortes = cortes;
    }

    /** El job corre después de responder: el avance se mira consultando la corrida (CA-026-01). */
    @PostMapping("/api/v1/corridas")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CorridaCrearResponse lanzar(
            @Valid @RequestBody CorridaCrearRequest cuerpo, @AuthenticationPrincipal UsuarioAutenticado usuario) {
        String banco = catalogos
                .codigoDeBanco(cuerpo.bancoId())
                .orElseThrow(() -> ErrorDeLaApi.campoNoValido("bancoId", "no existe el banco " + cuerpo.bancoId()));
        long corridaId = corridas.lanzar(banco, cuerpo.corteId(), cuerpo.etapaPedida(), usuario.id())
                .corridaId();
        Optional<ColaDeCorridas.Turno> turno = consultas.turno(corridaId);
        return new CorridaCrearResponse(
                corridaId,
                EN_EJECUCION,
                turno.isPresent(),
                turno.map(ColaDeCorridas.Turno::posicion).orElse(null),
                turno.map(ColaDeCorridas.Turno::corriendo).orElse(null));
    }

    @GetMapping("/api/v1/corridas/{id}")
    public CorridaResponse corrida(@PathVariable("id") long id) {
        DetalleDeCorrida corrida =
                consultas.detalle(id).orElseThrow(() -> ErrorDeLaApi.noEncontrado("No existe la corrida " + id));
        return new CorridaResponse(
                corrida.id(),
                corrida.tipo(),
                corrida.corridaOrigenId(),
                corrida.estado(),
                corrida.packVersion(),
                corrida.gitCommit(),
                corrida.parametrosVersionId(),
                corrida.parametrosHash(),
                corrida.iniciadaAt(),
                corrida.finalizadaAt(),
                corrida.resultados().map(CorridaController::resultados).orElse(null),
                corrida.resultados().map(CorridaController::montos).orElse(null),
                corrida.resultados()
                        .flatMap(CorridaQueryService::pctCruce)
                        .map(BigDecimal::toPlainString)
                        .orElse(null),
                null,
                new CorridaResponse.Desglose(
                        corrida.desglose().getOrDefault("COMISION", Money.CERO).toString(),
                        corrida.desglose().getOrDefault("IVA", Money.CERO).toString(),
                        corrida.desglose().getOrDefault("RENTA", Money.CERO).toString()),
                corrida.insumos().stream()
                        .map(insumo -> new CorridaResponse.Insumo(
                                insumo.archivoId(), insumo.nombre(), insumo.tipo(), insumo.hash(), insumo.recibidoAt()))
                        .toList());
    }

    /** El avance de una corrida, que el panel sondea mientras se ejecuta (OPA-016; AP-221). */
    @GetMapping("/api/v1/corridas/{id}/progreso")
    public ProgresoResponse progreso(@PathVariable("id") long id) {
        ProgresoDeCorrida progreso =
                consultas.progreso(id).orElseThrow(() -> ErrorDeLaApi.noEncontrado("No existe la corrida " + id));
        return new ProgresoResponse(
                progreso.corridaId(),
                progreso.estado(),
                progreso.paso(),
                progreso.pasoEtiqueta(),
                progreso.procesados(),
                progreso.total(),
                progreso.porcentaje(),
                progreso.etaSegundos().orElse(null),
                progreso.iniciadaAt(),
                progreso.actualizadoAt(),
                progreso.error().orElse(null),
                progreso.enCola().isPresent(),
                progreso.enCola().map(ColaDeCorridas.Turno::posicion).orElse(null),
                progreso.enCola().map(ColaDeCorridas.Turno::corriendo).orElse(null));
    }

    /**
     * El resumen de una corrida en Excel (OPA-020): la ecuación de control, el desglose, los avisos, los insumos y, en la
     * última hoja, su sello (AP-396). Una corrida sin terminar sale sin ecuación ni desglose.
     */
    @GetMapping("/api/v1/corridas/{id}/resumen.xlsx")
    public ResponseEntity<StreamingResponseBody> resumen(@PathVariable("id") long id) {
        DetalleDeCorrida corrida =
                consultas.detalle(id).orElseThrow(() -> ErrorDeLaApi.noEncontrado("No existe la corrida " + id));
        List<LibroDeSalida.Hoja> libro = hojasDelResumen(corrida);
        return DescargaDeExcel.de("corrida-" + id + "-resumen.xlsx", salida -> LibroDeSalida.escribir(libro, salida));
    }

    private List<LibroDeSalida.Hoja> hojasDelResumen(DetalleDeCorrida corrida) {
        Optional<ResultadosDeCorrida> resultados = corrida.resultados();
        List<LibroDeSalida.Hoja> hojas = new ArrayList<>();
        hojas.add(new LibroDeSalida.Hoja(
                "Resumen",
                List.of("Campo", "Valor"),
                List.of(
                        List.of(
                                "Liquidador",
                                catalogos.nombreDeBanco(corrida.bancoId()).orElse(NINGUNO)),
                        List.of(
                                "Corte",
                                cortes.porId(corrida.corteId())
                                        .map(corte -> corte.fechaDesde() + " a " + corte.fechaHasta())
                                        .orElse(NINGUNO)),
                        List.of("Tipo", EnPalabras.tipoDeCorrida(corrida.tipo())),
                        List.of("Estado", EnPalabras.estadoDeLaCorrida(corrida.estado())),
                        List.of("Inicio", fecha(corrida.iniciadaAt())),
                        List.of("Fin", fecha(corrida.finalizadaAt())),
                        List.of(
                                "Cuadra",
                                resultados.map(r -> r.cuadra() ? "Sí" : "No").orElse(NINGUNO)),
                        List.of(
                                "Porcentaje de cruce",
                                resultados
                                        .flatMap(CorridaQueryService::pctCruce)
                                        .map(pct -> pct.toPlainString() + " %")
                                        .orElse(NINGUNO))),
                Collections.nCopies(2, TipoDeColumna.TEXTO),
                Presentacion.FICHA));
        resultados.ifPresent(terminada -> {
            hojas.add(new LibroDeSalida.Hoja(
                    "Ecuación de control",
                    List.of("Término", "Vales", "Importe"),
                    ecuacion(terminada),
                    List.of(TipoDeColumna.TEXTO, TipoDeColumna.ENTERO, TipoDeColumna.IMPORTE),
                    Presentacion.FICHA));
            hojas.add(new LibroDeSalida.Hoja(
                    "Desglose",
                    List.of("Concepto", "Importe"),
                    List.of(
                            List.of("Comisión", importe(corrida, "COMISION")),
                            List.of("IVA", importe(corrida, "IVA")),
                            List.of("Retención", importe(corrida, "RENTA"))),
                    List.of(TipoDeColumna.TEXTO, TipoDeColumna.IMPORTE),
                    Presentacion.FICHA));
            hojas.add(new LibroDeSalida.Hoja(
                    "Avisos",
                    List.of("Aviso"),
                    terminada.avisos().stream().map(List::of).toList(),
                    List.of(TipoDeColumna.TEXTO),
                    Presentacion.LISTA));
        });
        hojas.add(new LibroDeSalida.Hoja(
                "Insumos",
                List.of("Archivo", "Tipo", "Recibido"),
                corrida.insumos().stream()
                        .map(insumo -> List.of(
                                insumo.nombre(), EnPalabras.tipoDeArchivo(insumo.tipo()), fecha(insumo.recibidoAt())))
                        .toList(),
                Collections.nCopies(3, TipoDeColumna.TEXTO),
                Presentacion.LISTA));
        hojas.add(datosTecnicos(corrida));
        return hojas;
    }

    /** El sello de la corrida y la huella de cada insumo, aparte de los datos del negocio (AP-396). */
    private static LibroDeSalida.Hoja datosTecnicos(DetalleDeCorrida corrida) {
        List<List<String>> filas = new ArrayList<>(List.of(
                List.of("Corrida", Long.toString(corrida.id())),
                List.of("Número interno del corte", Long.toString(corrida.corteId())),
                List.of("Versión del pack", corrida.packVersion()),
                List.of("Commit del pack", corrida.gitCommit()),
                List.of(
                        "Versión de parámetros",
                        Optional.ofNullable(corrida.parametrosVersionId())
                                .map(Object::toString)
                                .orElse(NINGUNO))));
        corrida.insumos().forEach(insumo -> filas.add(List.of("Huella SHA-256 de " + insumo.nombre(), insumo.hash())));
        return new LibroDeSalida.Hoja(
                "Datos técnicos",
                List.of("Campo", "Valor"),
                filas,
                Collections.nCopies(2, TipoDeColumna.TEXTO),
                Presentacion.FICHA);
    }

    private static List<List<String>> ecuacion(ResultadosDeCorrida resultados) {
        List<List<String>> filas = new ArrayList<>();
        filas.add(termino(resultados, "Total del archivo", ResultadosDeCorrida.TOTAL));
        filas.add(termino(resultados, "Conciliados", TerminoDeControl.CONCILIADAS.clave()));
        filas.add(termino(resultados, "Pendientes legítimos", TerminoDeControl.PENDIENTES_LEGITIMAS.clave()));
        filas.add(termino(resultados, "Errores", TerminoDeControl.ERRORES_ABIERTOS.clave()));
        filas.add(termino(resultados, "Débiles por confirmar", TerminoDeControl.PROPUESTAS_DEBILES.clave()));
        filas.add(termino(resultados, "Sobrantes", TerminoDeControl.SOBRANTES.clave()));
        filas.add(termino(resultados, "Rechazados por el liquidador", TerminoDeControl.RECHAZADAS.clave()));
        filas.add(termino(resultados, "Esperando al banco", TerminoDeControl.ESPERANDO_BANCO.clave()));
        filas.add(termino(resultados, "Excluidos", "excluidas"));
        filas.add(List.of(
                "Diferencia",
                Long.toString(resultados.diferenciaConteo()),
                resultados.diferenciaMonto().toString()));
        return filas;
    }

    private static List<String> termino(ResultadosDeCorrida resultados, String nombre, String clave) {
        return List.of(
                nombre,
                Long.toString(resultados.conteo(clave)),
                resultados.monto(clave).toString());
    }

    private static String importe(DetalleDeCorrida corrida, String concepto) {
        return corrida.desglose().getOrDefault(concepto, Money.CERO).toString();
    }

    /** En la hora de Ecuador, que es la del negocio. */
    private static String fecha(OffsetDateTime instante) {
        return instante == null
                ? NINGUNO
                : instante.atZoneSameInstant(Reloj.ZONA_NEGOCIO).format(FECHA_Y_HORA);
    }

    /** Las corridas, con filtros y páginas (OPA-012), de la más reciente a la más antigua o al revés. */
    @GetMapping("/api/v1/corridas")
    public PaginaResponse<CorridaResumenResponse> lista(
            @RequestParam(name = "bancoId", required = false) Long bancoId,
            @RequestParam(name = "corteId", required = false) Long corteId,
            @RequestParam(name = "periodo", required = false) String periodo,
            @RequestParam(name = "tipo", required = false) String tipo,
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "page", defaultValue = "0") int pagina,
            @RequestParam(name = "size", defaultValue = "50") int tamano,
            @RequestParam(name = "sort", defaultValue = "iniciadaAt,desc") String orden) {
        if (pagina < 0) {
            throw ErrorDeLaApi.campoNoValido("page", "no puede ser negativa");
        }
        if (tamano < 1 || tamano > TAMANO_MAXIMO) {
            throw ErrorDeLaApi.campoNoValido("size", "debe estar entre 1 y " + TAMANO_MAXIMO);
        }
        if (!ORDENES.contains(orden)) {
            throw ErrorDeLaApi.campoNoValido("sort", "debe ser uno de " + ORDENES);
        }
        PaginaDeCorridas resultado = consultas.lista(
                new FiltrosDeCorridas(
                        Optional.ofNullable(bancoId),
                        Optional.ofNullable(corteId),
                        Optional.ofNullable(tipo),
                        Optional.ofNullable(estado),
                        Optional.ofNullable(periodo).map(CorridaController::periodo)),
                orden.endsWith(",desc"),
                pagina,
                tamano);
        return new PaginaResponse<>(
                resultado.contenido().stream().map(CorridaController::resumen).toList(),
                resultado.pagina(),
                resultado.tamano(),
                resultado.totalElementos(),
                resultado.totalPaginas());
    }

    /** Una corrida en una lista, como la devuelven la lista y el corte. */
    public static CorridaResumenResponse resumen(CorridaResumida corrida) {
        return new CorridaResumenResponse(
                corrida.id(),
                corrida.bancoId(),
                corrida.corteId(),
                corrida.tipo(),
                corrida.estado(),
                corrida.iniciadaAt(),
                corrida.finalizadaAt().orElse(null),
                corrida.cuadra().orElse(null),
                corrida.pctCruce().map(BigDecimal::toPlainString).orElse(null));
    }

    private static YearMonth periodo(String texto) {
        try {
            return YearMonth.parse(texto);
        } catch (DateTimeParseException e) {
            throw ErrorDeLaApi.campoNoValido("periodo", "debe ser un mes AAAA-MM");
        }
    }

    private static CorridaResponse.Montos montos(ResultadosDeCorrida resultados) {
        return new CorridaResponse.Montos(
                resultados.monto(TerminoDeControl.CONCILIADAS.clave()).toString(),
                resultados.monto(TerminoDeControl.PENDIENTES_LEGITIMAS.clave()).toString(),
                resultados.monto(TerminoDeControl.ERRORES_ABIERTOS.clave()).toString(),
                resultados.monto(TerminoDeControl.SOBRANTES.clave()).toString(),
                resultados.monto("excluidas").toString(),
                resultados.monto(TerminoDeControl.RECHAZADAS.clave()).toString(),
                resultados.monto(TerminoDeControl.PROPUESTAS_DEBILES.clave()).toString(),
                resultados.monto(TerminoDeControl.ESPERANDO_BANCO.clave()).toString());
    }

    private static CorridaResponse.Resultados resultados(ResultadosDeCorrida resultados) {
        return new CorridaResponse.Resultados(
                resultados.conteo("conciliadas"),
                resultados.conteo("pendientes_legitimas"),
                resultados.conteo("errores_abiertos"),
                resultados.conteo("sobrantes"),
                resultados.conteo("excluidas"),
                resultados.conteo("rechazadas"),
                resultados.conteo("propuestas_debiles"),
                resultados.conteo(TerminoDeControl.ESPERANDO_BANCO.clave()),
                resultados.conteo("total"),
                resultados.monto("total").toString(),
                new CorridaResponse.Diferencia(
                        resultados.diferenciaConteo(),
                        resultados.diferenciaMonto().toString()),
                resultados.avisos(),
                resultados.cuadra());
    }
}
