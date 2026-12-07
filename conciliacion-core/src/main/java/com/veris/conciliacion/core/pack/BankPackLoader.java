package com.veris.conciliacion.core.pack;

import com.veris.conciliacion.core.canonical.CamposCanonicos;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import tools.jackson.databind.JsonNode;

/**
 * Valida y compila los packs (DOC-013 §3.1.7; TSK-015). Recibe el contenido en memoria: quien lee {@code config/}
 * es {@code batch}, o la prueba de la construcción (AP-186).
 *
 * <p>Primero el pack común, porque los demás usan sus campos canónicos y su calendario. Un pack roto nunca detiene
 * la carga: queda deshabilitado con sus errores y los demás siguen. Si el común es inválido, no se habilita ningún
 * liquidador.
 */
public final class BankPackLoader {

    /** Clave del pack común en {@link PackLoadReport#deshabilitados()}. */
    public static final String CARPETA_COMUN = "common";

    private static final Set<TipoArchivo> OBLIGATORIOS_LIQUIDADOR =
            EnumSet.of(TipoArchivo.BANK, TipoArchivo.MATCHING, TipoArchivo.CALCULOS, TipoArchivo.CONTABILIZACION);
    private static final Set<TipoArchivo> OBLIGATORIOS_COMUN =
            EnumSet.of(TipoArchivo.COMMON, TipoArchivo.CAMPOS_CANONICOS);

    private final ValidadorEsquemas esquemas;

    /**
     * @throws IllegalArgumentException si falta un esquema o no es válido
     */
    public BankPackLoader(EsquemasPack esquemas) {
        this.esquemas = new ValidadorEsquemas(esquemas);
    }

    /**
     * Valida y compila el pack común y los de los liquidadores.
     *
     * @param gitCommit commit del que viene {@code config/}; se sella en cada pack, pero no forma parte de la huella
     */
    public PackLoadReport cargar(ContenidoPack comun, List<ContenidoPack> liquidadores, String gitCommit) {
        comprobarEntrada(comun, liquidadores, gitCommit);
        Map<String, BankPack> habilitados = new TreeMap<>();
        Map<String, List<PackValidationError>> deshabilitados = new TreeMap<>();
        List<PackValidationError> advertencias = new ArrayList<>();

        Validacion delComun = validar(comun, null, null);
        Optional<BankPack> packComun = Optional.empty();
        if (delComun.hallazgos().hayErrores()) {
            deshabilitados.put(CARPETA_COMUN, delComun.hallazgos().errores());
        } else {
            packComun = Optional.of(compilar(delComun, gitCommit));
            advertencias.addAll(delComun.hallazgos().avisos());
        }

        for (ContenidoPack contenido : liquidadores) {
            if (packComun.isEmpty()) {
                deshabilitados.put(contenido.carpeta(), List.of(sinComun(contenido)));
                continue;
            }
            Validacion validacion = validar(contenido, delComun.leido(), delComun.campos());
            if (validacion.hallazgos().hayErrores()) {
                deshabilitados.put(contenido.carpeta(), validacion.hallazgos().errores());
            } else {
                habilitados.put(contenido.carpeta(), compilar(validacion, gitCommit));
                advertencias.addAll(validacion.hallazgos().avisos());
            }
        }
        return new PackLoadReport(packComun, habilitados, deshabilitados, advertencias);
    }

    private static void comprobarEntrada(ContenidoPack comun, List<ContenidoPack> liquidadores, String gitCommit) {
        Objects.requireNonNull(comun, "comun");
        Objects.requireNonNull(liquidadores, "liquidadores");
        if (gitCommit == null || gitCommit.isBlank()) {
            throw new IllegalArgumentException("Falta el commit de config/");
        }
        if (comun.ambito() != AmbitoPack.COMUN) {
            throw new IllegalArgumentException("El pack común tiene que tener ámbito COMUN");
        }
        Set<String> carpetas = new HashSet<>();
        for (ContenidoPack contenido : liquidadores) {
            if (contenido.ambito() != AmbitoPack.LIQUIDADOR) {
                throw new IllegalArgumentException("El pack " + contenido.carpeta() + " no es de un liquidador");
            }
            if (!carpetas.add(contenido.carpeta())) {
                throw new IllegalArgumentException("El pack " + contenido.carpeta() + " llega dos veces");
            }
        }
    }

    private Validacion validar(ContenidoPack contenido, PackLeido comun, CamposCanonicos camposDelComun) {
        Hallazgos hallazgos = new Hallazgos(PackLeido.prefijo(contenido));
        Map<String, TipoArchivo> tipos = new HashMap<>();
        Map<String, JsonNode> arboles = new HashMap<>();
        contenido.archivos().forEach((ruta, texto) -> leer(contenido.ambito(), ruta, texto, tipos, arboles, hallazgos));
        PackLeido leido = new PackLeido(contenido, Map.copyOf(tipos), Map.copyOf(arboles));
        obligatorios(leido, hallazgos);
        ReglasDelPack.estructurales(leido, hallazgos);
        arboles.forEach((ruta, arbol) -> esquemas.validar(tipos.get(ruta), arbol)
                .forEach(fallo -> hallazgos.error("V1", ruta, fallo.jsonPointer(), fallo.mensaje())));
        if (hallazgos.hayErrores()) {
            return new Validacion(leido, hallazgos, ModoPack.BORRADOR, camposDelComun);
        }
        CamposCanonicos campos = contenido.ambito() == AmbitoPack.COMUN
                ? CamposCanonicos.desde(leido.arbol(TipoArchivo.CAMPOS_CANONICOS))
                : camposDelComun;
        ModoPack modo = ModoPack.desdeYaml(Recorrido.texto(modo(leido)));
        ReglasDelPack.semanticas(leido, comun, campos, hallazgos);
        PendientesDelPack.revisar(leido, comun, campos, modo, hallazgos);
        CausalesDelPack.revisar(leido, campos, hallazgos);
        return new Validacion(leido, hallazgos, modo, campos);
    }

    private static void leer(
            AmbitoPack ambito,
            String ruta,
            String texto,
            Map<String, TipoArchivo> tipos,
            Map<String, JsonNode> arboles,
            Hallazgos hallazgos) {
        Optional<TipoArchivo> tipo = TipoArchivo.de(ambito, ruta);
        if (tipo.isEmpty()) {
            hallazgos.error("V1", ruta, "", "El archivo no es de ninguno de los tipos de un pack");
            return;
        }
        try {
            arboles.put(ruta, LectorYaml.leer(texto));
            tipos.put(ruta, tipo.get());
        } catch (LectorYaml.YamlNoValido e) {
            hallazgos.error("V1", ruta, "", "No se puede leer como YAML: " + e.getMessage());
        }
    }

    private static void obligatorios(PackLeido leido, Hallazgos hallazgos) {
        boolean esComun = leido.contenido().ambito() == AmbitoPack.COMUN;
        for (TipoArchivo tipo : esComun ? OBLIGATORIOS_COMUN : OBLIGATORIOS_LIQUIDADOR) {
            // Si llegó pero no se pudo leer, ya tiene su error
            if (!leido.contenido().archivos().containsKey(nombreDe(tipo))) {
                hallazgos.error("V1", nombreDe(tipo), "", "Falta el archivo");
            }
        }
        if (!esComun && leido.de(TipoArchivo.LAYOUT).isEmpty()) {
            hallazgos.error("V1", "layouts/", "", "El pack no tiene ningún layout");
        }
    }

    private static String nombreDe(TipoArchivo tipo) {
        return switch (tipo) {
            case BANK -> "bank.yaml";
            case MATCHING -> "matching.yaml";
            case CALCULOS -> "calculos.yaml";
            case CONTABILIZACION -> "contabilizacion.yaml";
            case COMMON -> "common.yaml";
            case CAMPOS_CANONICOS -> "campos-canonicos.yaml";
            case LAYOUT, FERIADOS -> throw new IllegalArgumentException("Sin nombre fijo: " + tipo);
        };
    }

    private static JsonNode modo(PackLeido leido) {
        return leido.contenido().ambito() == AmbitoPack.COMUN
                ? leido.arbol(TipoArchivo.COMMON).path("modo")
                : leido.arbol(TipoArchivo.BANK).path("banco").path("modo");
    }

    private static BankPack compilar(Validacion validacion, String gitCommit) {
        PackLeido leido = validacion.leido();
        boolean esComun = leido.contenido().ambito() == AmbitoPack.COMUN;
        JsonNode manifiesto = esComun ? leido.arbol(TipoArchivo.COMMON) : leido.arbol(TipoArchivo.BANK);
        String config = HuellaPack.configCanonica(leido);
        BankPackRef ref = new BankPackRef(
                esComun ? null : Recorrido.texto(manifiesto.path("banco").path("id")),
                Recorrido.texto(manifiesto.path("pack_version")),
                gitCommit,
                HuellaPack.sha256(config),
                manifiesto.path("schema_version").intValue());
        return new BankPack(ref, leido.contenido().ambito(), validacion.modo(), config);
    }

    private static PackValidationError sinComun(ContenidoPack contenido) {
        return new PackValidationError(
                PackLeido.prefijo(contenido),
                "",
                "V3",
                "El pack común no es válido: sin sus campos canónicos no se puede validar ningún liquidador",
                true);
    }

    /** El estado de un pack al terminar de validarlo. */
    private record Validacion(PackLeido leido, Hallazgos hallazgos, ModoPack modo, CamposCanonicos campos) {}
}
