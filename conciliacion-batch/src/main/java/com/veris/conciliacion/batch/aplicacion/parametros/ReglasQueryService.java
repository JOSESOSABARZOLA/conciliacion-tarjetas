package com.veris.conciliacion.batch.aplicacion.parametros;

import com.veris.conciliacion.batch.persistencia.parametros.BankPackFila;
import com.veris.conciliacion.batch.persistencia.parametros.BankPackRepository;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Las reglas por liquidador (SCR-018; HU-060; AP-231): las versiones desplegadas de cada pack, su configuración canónica,
 * los parámetros efectivos y qué cambió entre dos versiones. Solo lee. Los parámetros efectivos son, por ahora, los del
 * pack: las versiones publicadas llegan con SCR-019 (incremento 5).
 */
@Service
public class ReglasQueryService {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String ARCHIVOS = "archivos";
    private static final String PARAMETROS = "parametros";

    /** Una versión desplegada; {@code vigente} si es la que está cargada ahora. */
    public record VersionDeReglas(
            long id,
            String ambito,
            Optional<Long> bancoId,
            String packVersion,
            String gitCommit,
            OffsetDateTime desplegadoAt,
            boolean vigente) {}

    /** Un parámetro con el valor que manda y de dónde sale. */
    public record ParametroEfectivo(String clave, JsonNode valor, Optional<String> fuente, String origen) {}

    public record Reglas(VersionDeReglas version, JsonNode config, List<ParametroEfectivo> parametrosEfectivos) {}

    public record Diferencia(String archivo, String ruta, String cambio, JsonNode antes, JsonNode despues) {}

    private final BankPackRepository packs;
    private final BankPackQueryService desplegados;

    public ReglasQueryService(BankPackRepository packs, BankPackQueryService desplegados) {
        this.packs = packs;
        this.desplegados = desplegados;
    }

    /** Sin banco, las de todos y las del pack común; de la más reciente a la más antigua. */
    @Transactional(readOnly = true)
    public List<VersionDeReglas> versiones(Optional<Long> bancoId) {
        Set<Long> vigentes = vigentes();
        List<BankPackFila> filas = bancoId.map(packs::findByBancoIdOrderByDesplegadoAtDescIdDesc)
                .orElseGet(packs::findAllByOrderByDesplegadoAtDescIdDesc);
        return filas.stream().map(fila -> version(fila, vigentes)).toList();
    }

    @Transactional(readOnly = true)
    public Optional<Reglas> reglas(long id) {
        return packs.findById(id).map(fila -> {
            JsonNode config = JSON.readTree(fila.getConfig());
            return new Reglas(version(fila, vigentes()), config, efectivos(fila, config));
        });
    }

    /**
     * Qué cambió de {@code contra} a {@code id}: solo entre versiones del mismo liquidador o del pack común.
     *
     * @return vacío si alguna de las dos no existe
     * @throws ReglasNoComparables si son de ámbitos o liquidadores distintos
     */
    @Transactional(readOnly = true)
    public Optional<List<Diferencia>> diferencias(long id, long contra) {
        Optional<BankPackFila> esta = packs.findById(id);
        Optional<BankPackFila> otra = packs.findById(contra);
        if (esta.isEmpty() || otra.isEmpty()) {
            return Optional.empty();
        }
        if (!esta.get().getAmbito().equals(otra.get().getAmbito())
                || !Objects.equals(esta.get().getBancoId(), otra.get().getBancoId())) {
            throw new ReglasNoComparables("Solo se comparan versiones del mismo liquidador o del pack común: " + id
                    + " y " + contra + " no lo son");
        }
        JsonNode despues = JSON.readTree(esta.get().getConfig()).path(ARCHIVOS);
        JsonNode antes = JSON.readTree(otra.get().getConfig()).path(ARCHIVOS);
        return Optional.of(ComparadorDeConfig.comparar(antes, despues).stream()
                .map(cambio -> new Diferencia(
                        cambio.archivo(), cambio.ruta(), cambio.cambio(), cambio.antes(), cambio.despues()))
                .toList());
    }

    /**
     * Los parámetros del pack común vigente y, encima, los del propio pack: hoy solo el pack común los declara
     * ({@code common.yaml}, AP-190).
     */
    private List<ParametroEfectivo> efectivos(BankPackFila fila, JsonNode config) {
        Map<String, ParametroEfectivo> porClave = new LinkedHashMap<>();
        if (!"COMUN".equals(fila.getAmbito())) {
            desplegados
                    .comun()
                    .flatMap(comun -> packs.findById(comun.bankPackId()))
                    .ifPresent(comun -> parametrosDe(JSON.readTree(comun.getConfig()))
                            .forEach(parametro -> porClave.put(parametro.clave(), parametro)));
        }
        parametrosDe(config).forEach(parametro -> porClave.put(parametro.clave(), parametro));
        return List.copyOf(porClave.values());
    }

    private static List<ParametroEfectivo> parametrosDe(JsonNode config) {
        List<ParametroEfectivo> parametros = new ArrayList<>();
        for (JsonNode archivo : config.path(ARCHIVOS)) {
            archivo.path(PARAMETROS)
                    .properties()
                    .forEach(entrada -> parametros.add(new ParametroEfectivo(
                            entrada.getKey(),
                            entrada.getValue().has("valor") ? entrada.getValue().get("valor") : entrada.getValue(),
                            Optional.ofNullable(entrada.getValue().get("fuente"))
                                    .map(JsonNode::asString),
                            "PACK")));
        }
        return parametros;
    }

    private Set<Long> vigentes() {
        Set<Long> ids = desplegados.estado().habilitados().values().stream()
                .map(PackDesplegado::bankPackId)
                .collect(Collectors.toCollection(HashSet::new));
        desplegados.comun().ifPresent(comun -> ids.add(comun.bankPackId()));
        return ids;
    }

    private static VersionDeReglas version(BankPackFila fila, Set<Long> vigentes) {
        return new VersionDeReglas(
                fila.getId(),
                fila.getAmbito(),
                Optional.ofNullable(fila.getBancoId()),
                fila.getPackVersion(),
                fila.getGitCommit(),
                fila.getDesplegadoAt(),
                vigentes.contains(fila.getId()));
    }
}
