package com.veris.conciliacion.batch.aplicacion.corrida;

import com.veris.conciliacion.batch.aplicacion.calculo.CalculoQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.DescripcionDeArchivo;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.parametros.PackDesplegado;
import com.veris.conciliacion.batch.persistencia.corrida.CorridaRepository;
import com.veris.conciliacion.batch.persistencia.corrida.CorridaRepository.CorridaFila;
import com.veris.conciliacion.core.canonical.Money;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Consultas de las corridas. Solo lee. */
@Service
public class CorridaQueryService {

    private static final String COMPLETADA = "COMPLETADA";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final CorridaRepository corridas;
    private final BankPackQueryService packs;
    private final IngestaQueryService ingesta;
    private final CalculoQueryService calculos;

    public CorridaQueryService(
            CorridaRepository corridas,
            BankPackQueryService packs,
            IngestaQueryService ingesta,
            CalculoQueryService calculos) {
        this.corridas = corridas;
        this.packs = packs;
        this.ingesta = ingesta;
        this.calculos = calculos;
    }

    /**
     * Lo que se selló en una corrida, para sus pasos.
     *
     * @param pack el pack sellado, que tiene que seguir desplegado
     * @param insumos los archivos que concilia
     */
    public record CorridaSellada(
            long id,
            long bancoId,
            PackDesplegado pack,
            long cargaReporteId,
            long corteId,
            String estado,
            List<Long> insumos) {}

    /**
     * @throws IllegalStateException si la corrida no existe o el pack sellado ya no está desplegado: la corrida se
     *     ejecuta con su pack o no se ejecuta (DOC-013 §3.1.6)
     */
    @Transactional(readOnly = true)
    public CorridaSellada sellada(long corridaId) {
        CorridaFila corrida = corridas.porId(corridaId)
                .orElseThrow(() -> new IllegalStateException("No existe la corrida " + corridaId));
        PackDesplegado pack = packs.porId(corrida.bankPackId())
                .orElseThrow(() -> new IllegalStateException("La corrida " + corridaId + " se selló con el pack "
                        + corrida.bankPackId() + ", que ya no está desplegado"));
        return new CorridaSellada(
                corrida.id(),
                corrida.bancoId(),
                pack,
                corrida.cargaReporteId(),
                corrida.corteId(),
                corrida.estado(),
                corridas.archivos(corridaId));
    }

    /** La última corrida completada de un corte y si cuadra su ecuación de control (DEC-007). */
    public record UltimaCorrida(long id, boolean cuadra) {}

    /** De ella depende poder exportar el corte (CA-024-02). */
    @Transactional(readOnly = true)
    public Optional<UltimaCorrida> ultimaCompletada(long corteId) {
        return corridas.ultimaCompletada(corteId).map(corrida -> new UltimaCorrida(corrida.id(), corrida.cuadra()));
    }

    @Transactional(readOnly = true)
    public boolean hayEnEjecucion(long corteId) {
        return corridas.hayEnEjecucion(corteId);
    }

    @Transactional(readOnly = true)
    public Optional<String> estado(long corridaId) {
        return corridas.porId(corridaId).map(CorridaFila::estado);
    }

    /**
     * Lo que guardó la corrida al terminar (versión 1 de {@code corridas.resultados}): cada término de la ecuación en
     * registros y en monto, si cuadra, la diferencia y los avisos.
     */
    public record ResultadosDeCorrida(
            Map<String, Long> conteos,
            Map<String, Money> montos,
            boolean cuadraConteo,
            boolean cuadraMonto,
            long diferenciaConteo,
            Money diferenciaMonto,
            List<String> avisos) {

        /** La clave de todos los vales de la corrida en {@code conteos} y {@code montos}, junto a los términos. */
        public static final String TOTAL = "total";

        public boolean cuadra() {
            return cuadraConteo && cuadraMonto;
        }

        public long conteo(String termino) {
            return conteos.getOrDefault(termino, 0L);
        }

        public Money monto(String termino) {
            return montos.getOrDefault(termino, Money.CERO);
        }
    }

    /** Una corrida con su sello, sus fechas, su resultado si terminó, el desglose de cálculos y sus insumos. */
    public record DetalleDeCorrida(
            long id,
            long bancoId,
            long corteId,
            String tipo,
            Long corridaOrigenId,
            String estado,
            String packVersion,
            String gitCommit,
            Long parametrosVersionId,
            String parametrosHash,
            OffsetDateTime iniciadaAt,
            OffsetDateTime finalizadaAt,
            Optional<ResultadosDeCorrida> resultados,
            Map<String, Money> desglose,
            List<DescripcionDeArchivo> insumos) {}

    @Transactional(readOnly = true)
    public Optional<DetalleDeCorrida> detalle(long corridaId) {
        return corridas.detalle(corridaId)
                .map(corrida -> new DetalleDeCorrida(
                        corrida.id(),
                        corrida.bancoId(),
                        corrida.corteId(),
                        corrida.tipo(),
                        corrida.corridaOrigenId(),
                        corrida.estado(),
                        corrida.packVersion(),
                        corrida.gitCommit(),
                        corrida.parametrosVersionId(),
                        corrida.parametrosHash(),
                        corrida.iniciadaAt(),
                        corrida.finalizadaAt(),
                        resultados(corrida.resultados()),
                        calculos.totalesPorConcepto(corrida.id()),
                        ingesta.descripciones(corridas.archivos(corrida.id()))));
    }

    /** Las corridas que usó cada archivo, como insumo o como carga del reporte del ERP, en orden. */
    @Transactional(readOnly = true)
    public Map<Long, List<Long>> corridasDeArchivos(Collection<Long> archivoIds) {
        Map<Long, List<Long>> porArchivo = new HashMap<>();
        corridas.usosDeArchivos(archivoIds)
                .forEach(uso -> porArchivo
                        .computeIfAbsent(uso.archivoId(), id -> new ArrayList<>())
                        .add(uso.corridaId()));
        return porArchivo;
    }

    /** Si alguno de los archivos lo usó una corrida completada: su resultado está sellado (AP-219). */
    @Transactional(readOnly = true)
    public boolean algunoEnCorridaCompletada(Collection<Long> archivoIds) {
        return corridas.usosDeArchivos(archivoIds).stream().anyMatch(uso -> COMPLETADA.equals(uso.estado()));
    }

    /** La última corrida de un corte, en cualquier estado. */
    public record UltimaDelCorte(long id, String estado) {}

    @Transactional(readOnly = true)
    public Optional<UltimaDelCorte> ultimaDelCorte(long corteId) {
        return corridas.ultimaDelCorte(corteId).map(corrida -> new UltimaDelCorte(corrida.id(), corrida.estado()));
    }

    /** Solo una corrida completada tiene sus términos; la fallida guarda otra cosa. */
    private static Optional<ResultadosDeCorrida> resultados(String texto) {
        if (texto == null) {
            return Optional.empty();
        }
        JsonNode json = JSON.readTree(texto);
        if (!json.path("conteos").isObject()) {
            return Optional.empty();
        }
        Map<String, Long> conteos = new LinkedHashMap<>();
        json.path("conteos")
                .properties()
                .forEach(termino ->
                        conteos.put(termino.getKey(), termino.getValue().asLong()));
        Map<String, Money> montos = new LinkedHashMap<>();
        json.path("montos")
                .properties()
                .forEach(termino ->
                        montos.put(termino.getKey(), Money.de(termino.getValue().stringValue())));
        List<String> avisos = new ArrayList<>();
        json.path("avisos").forEach(aviso -> avisos.add(aviso.stringValue()));
        return Optional.of(new ResultadosDeCorrida(
                conteos,
                montos,
                json.path("cuadra_conteo").asBoolean(),
                json.path("cuadra_monto").asBoolean(),
                json.path("diferencia").path("conteo").asLong(),
                Money.de(json.path("diferencia").path("monto").stringValue()),
                List.copyOf(avisos)));
    }
}
