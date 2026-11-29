package com.veris.conciliacion.batch.aplicacion.parametros;

import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.configuracion.PropiedadesPacks;
import com.veris.conciliacion.core.pack.BankPack;
import com.veris.conciliacion.core.pack.BankPackLoader;
import com.veris.conciliacion.core.pack.PackLoadReport;
import com.veris.conciliacion.core.pack.PackValidationError;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Despliega los packs al arrancar, después de las migraciones (TECHNICAL_DESIGN FLN-18): los lee, los valida y
 * compila en el núcleo, y registra cada uno en {@code bank_packs}. Un pack inválido, una versión repetida con otro
 * contenido o un banco que no está en el catálogo deshabilitan solo ese pack; la aplicación arranca igual
 * (RNF-014). Si falta la carpeta, un esquema o el pack común, la aplicación no arranca.
 */
@Component
public class DespliegueDePacks implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(DespliegueDePacks.class);
    private static final String REGLA_DESPLIEGUE = "DESPLIEGUE";
    /** Los plugins de parser disponibles: ninguno hasta su registro (TSK-013). */
    private static final ComprobacionDePlugins PLUGINS = new ComprobacionDePlugins(Set.of());

    private final PropiedadesPacks propiedades;
    private final BankPackService packs;
    private final BankPackQueryService registro;
    private final CatalogoQueryService catalogos;

    public DespliegueDePacks(
            PropiedadesPacks propiedades,
            BankPackService packs,
            BankPackQueryService registro,
            CatalogoQueryService catalogos) {
        this.propiedades = propiedades;
        this.packs = packs;
        this.registro = registro;
        this.catalogos = catalogos;
    }

    @Override
    public void run(ApplicationArguments argumentos) {
        desplegar(Path.of(propiedades.ruta()), propiedades.commit());
    }

    /** Despliega los packs de esa carpeta y deja el resultado como el estado vigente de esta instancia. */
    public ResultadoDespliegue desplegar(Path config, String commit) {
        LectorCarpetaConfig.ConfigLeida leida = LectorCarpetaConfig.leer(config);
        PackLoadReport reporte =
                new BankPackLoader(leida.esquemas()).cargar(leida.comun(), leida.liquidadores(), commit);

        Map<String, PackDesplegado> habilitados = new TreeMap<>();
        Map<String, List<PackValidationError>> deshabilitados = new TreeMap<>(reporte.deshabilitados());
        Optional<PackDesplegado> comun = reporte.comun()
                .flatMap(pack -> registrar(BankPackLoader.CARPETA_COMUN, pack, Optional.empty(), deshabilitados));
        if (comun.isEmpty()) {
            reporte.habilitados()
                    .keySet()
                    .forEach(carpeta ->
                            deshabilitados.put(carpeta, List.of(motivo(carpeta, "El pack común no quedó desplegado"))));
        } else {
            reporte.habilitados().forEach((codigo, pack) -> {
                List<PackValidationError> sinPlugin = PLUGINS.inexistentes(pack);
                if (!sinPlugin.isEmpty()) {
                    deshabilitados.put(codigo, sinPlugin);
                    return;
                }
                Optional<Long> bancoId = catalogos.idDeBanco(codigo);
                if (bancoId.isEmpty()) {
                    deshabilitados.put(codigo, List.of(motivo(codigo, "El banco no está en el catálogo de bancos")));
                    return;
                }
                registrar(codigo, pack, bancoId, deshabilitados)
                        .ifPresent(desplegado -> habilitados.put(codigo, desplegado));
            });
        }

        List<PackValidationError> avisos = new ArrayList<>(reporte.advertencias());
        ResultadoDespliegue resultado = new ResultadoDespliegue(comun, habilitados, deshabilitados, avisos);
        registro.reemplazar(resultado);
        informar(resultado, commit);
        return resultado;
    }

    private Optional<PackDesplegado> registrar(
            String carpeta,
            BankPack pack,
            Optional<Long> bancoId,
            Map<String, List<PackValidationError>> deshabilitados) {
        try {
            return Optional.of(new PackDesplegado(packs.registrar(pack, bancoId), pack));
        } catch (VersionDePackRepetida e) {
            deshabilitados.put(carpeta, List.of(motivo(carpeta, e.getMessage())));
            return Optional.empty();
        }
    }

    private static PackValidationError motivo(String carpeta, String mensaje) {
        String archivo = BankPackLoader.CARPETA_COMUN.equals(carpeta) ? "common/" : "banks/" + carpeta + "/";
        return new PackValidationError(archivo, "", REGLA_DESPLIEGUE, mensaje, true);
    }

    private static void informar(ResultadoDespliegue resultado, String commit) {
        LOG.info(
                "Packs desplegados del commit {}: común {}, habilitados {}, deshabilitados {}, avisos {}",
                commit,
                resultado.comun().isPresent() ? "habilitado" : "deshabilitado",
                resultado.habilitados().keySet(),
                resultado.deshabilitados().keySet(),
                resultado.avisos().size());
        // ATE-08: un pack deshabilitado es una alerta técnica; su banco no se puede conciliar hasta corregirlo
        resultado
                .deshabilitados()
                .forEach((carpeta, errores) -> errores.forEach(error -> LOG.warn(
                        "Pack {} deshabilitado: {} {}{} {}",
                        carpeta,
                        error.reglaId(),
                        error.archivo(),
                        error.jsonPointer(),
                        error.mensaje())));
        resultado
                .avisos()
                .forEach(aviso -> LOG.debug(
                        "Aviso del pack: {} {}{} {}",
                        aviso.reglaId(),
                        aviso.archivo(),
                        aviso.jsonPointer(),
                        aviso.mensaje()));
    }
}
