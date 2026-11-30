package com.veris.conciliacion.batch.aplicacion.ingesta;

import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.parametros.PackDesplegado;
import com.veris.conciliacion.batch.configuracion.PropiedadesEntrada;
import com.veris.conciliacion.core.canonical.CamposCanonicos;
import com.veris.conciliacion.core.pack.LayoutDelPack;
import com.veris.conciliacion.core.pack.RolLayout;
import com.veris.conciliacion.core.parsing.HojaLeida;
import com.veris.conciliacion.core.parsing.LectorXls;
import com.veris.conciliacion.core.parsing.LecturaNoValida;
import com.veris.conciliacion.core.parsing.Normalizer;
import com.veris.conciliacion.core.parsing.ResultadoNormalizacion;
import com.veris.conciliacion.core.puertos.AlmacenArchivos;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Lee y normaliza un Excel de liquidación guardado en el almacén, con el layout de su pack: lo usan la validación
 * (TRX-02) y el paso {@code NORMALIZAR}, así que los dos leen igual. Solo lee.
 */
@Component
public class LecturaDeLiquidacion {

    private static final String FORMATO_XLS = "xls";

    private final AlmacenArchivos almacen;
    private final BankPackQueryService packs;
    private final Normalizer normalizer;
    private final PropiedadesEntrada limites;

    public LecturaDeLiquidacion(
            AlmacenArchivos almacen, BankPackQueryService packs, Normalizer normalizer, PropiedadesEntrada limites) {
        this.almacen = almacen;
        this.packs = packs;
        this.normalizer = normalizer;
        this.limites = limites;
    }

    /**
     * @param ruta dónde está el archivo en el almacén
     * @param nombre con qué nombre llegó: elige el layout y la marca por archivo, nunca una ruta
     * @throws LecturaNoValida si el pack no tiene layout para el archivo o el archivo no se puede leer con él
     */
    public ResultadoNormalizacion leer(String ruta, String nombre, PackDesplegado pack) {
        LayoutDelPack layout = layout(pack, nombre);
        CamposCanonicos campos = packs.comun()
                .flatMap(comun -> comun.pack().camposCanonicos())
                .orElseThrow(() -> new LecturaNoValida("El pack común no está habilitado"));
        HojaLeida hoja;
        try (InputStream contenido = almacen.abrir(ruta)) {
            hoja = LectorXls.leer(contenido, layout.archivo(), limites.filas());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return normalizer.normalizar(
                new Normalizer.Entrada(layout, campos, pack.pack().llavesExactas(), Map.of(), nombre, hoja));
    }

    /** El layout de liquidación en Excel del pack: el que admite el nombre del archivo o, si hay uno solo, ese. */
    private static LayoutDelPack layout(PackDesplegado pack, String nombre) {
        List<LayoutDelPack> candidatos = pack.pack().layouts().stream()
                .filter(layout -> layout.rol() == RolLayout.LIQUIDACION_ADQUIRENTE)
                .filter(layout -> FORMATO_XLS.equals(layout.archivo().formato()))
                .toList();
        List<LayoutDelPack> porNombre = candidatos.stream()
                .filter(layout -> layout.admiteNombre(nombre))
                .toList();
        if (porNombre.size() == 1) {
            return porNombre.getFirst();
        }
        if (candidatos.size() == 1) {
            return candidatos.getFirst();
        }
        throw new LecturaNoValida("El pack no tiene un único layout de liquidación en Excel 97-2003 para el archivo");
    }
}
