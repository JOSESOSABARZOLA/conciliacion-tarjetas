package com.veris.conciliacion.batch.aplicacion.ingesta;

import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.parametros.PackDesplegado;
import com.veris.conciliacion.batch.configuracion.PropiedadesEntrada;
import com.veris.conciliacion.core.calculation.ReglaDeRechazo;
import com.veris.conciliacion.core.canonical.CamposCanonicos;
import com.veris.conciliacion.core.expresiones.Valor;
import com.veris.conciliacion.core.pack.LayoutDelPack;
import com.veris.conciliacion.core.pack.RolLayout;
import com.veris.conciliacion.core.parsing.HojaLeida;
import com.veris.conciliacion.core.parsing.LectorXls;
import com.veris.conciliacion.core.parsing.LectorXlsx;
import com.veris.conciliacion.core.parsing.LecturaNoValida;
import com.veris.conciliacion.core.parsing.Normalizer;
import com.veris.conciliacion.core.parsing.ResultadoNormalizacion;
import com.veris.conciliacion.core.puertos.AlmacenArchivos;
import com.veris.conciliacion.core.puertos.EvaluadorExpresiones;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Lee y normaliza un Excel guardado en el almacén con el layout de su pack. La liquidación la leen igual la validación
 * (TRX-02) y el paso {@code NORMALIZAR}; el reporte de BC, la validación y la carga (TRX-12). Solo lee.
 */
@Component
public class LecturaDeExcel {

    private static final String FORMATO_XLS = "xls";
    private static final String FORMATO_XLSX = "xlsx";
    private static final Set<String> FORMATOS_EXCEL = Set.of(FORMATO_XLS, FORMATO_XLSX);

    private final AlmacenArchivos almacen;
    private final BankPackQueryService packs;
    private final Normalizer normalizer;
    private final EvaluadorExpresiones evaluador;
    private final PropiedadesEntrada limites;

    public LecturaDeExcel(
            AlmacenArchivos almacen,
            BankPackQueryService packs,
            Normalizer normalizer,
            EvaluadorExpresiones evaluador,
            PropiedadesEntrada limites) {
        this.almacen = almacen;
        this.packs = packs;
        this.normalizer = normalizer;
        this.evaluador = evaluador;
        this.limites = limites;
    }

    /**
     * Una liquidación, con el layout de liquidación en Excel del pack de su banco.
     *
     * @param ruta dónde está el archivo en el almacén
     * @param nombre con qué nombre llegó: elige el layout y la marca por archivo, nunca una ruta
     * @throws LecturaNoValida si el pack no tiene layout para el archivo o el archivo no se puede leer con él
     */
    public ResultadoNormalizacion liquidacion(String ruta, String nombre, PackDesplegado pack) {
        return leer(ruta, nombre, layoutDeLiquidacion(pack, nombre), pack.pack().llavesDeCruce(), Map.of(), pack);
    }

    /**
     * El reporte de cuentas por cobrar abiertas de BC, con el layout del pack común y sus parámetros (AP-190). Sus
     * llaves se normalizan como las de los liquidadores habilitados (AP-188).
     *
     * @throws LecturaNoValida si el pack común no tiene un único layout del reporte en Excel, o el archivo no se puede
     *     leer con él
     */
    public ResultadoNormalizacion reporteErp(String ruta, String nombre, PackDesplegado comun) {
        List<LayoutDelPack> layouts = comun.pack().layouts().stream()
                .filter(layout -> layout.rol() == RolLayout.PARTIDAS_ABIERTAS)
                .filter(LecturaDeExcel::enExcel)
                .toList();
        if (layouts.size() != 1) {
            throw new LecturaNoValida("El pack común no tiene un único layout del reporte de BC en Excel");
        }
        return leer(
                ruta,
                nombre,
                layouts.getFirst(),
                packs.llavesDeLosLiquidadores(),
                comun.pack().parametros(),
                comun);
    }

    /**
     * El estado de cuenta del banco receptor, con el layout del pack común (AP-226; confirmado en AP-278).
     *
     * @throws LecturaNoValida si el pack común no tiene un único layout del estado de cuenta en Excel, o el archivo no
     *     se puede leer con él
     */
    public ResultadoNormalizacion estadoDeCuenta(String ruta, String nombre, PackDesplegado comun) {
        List<LayoutDelPack> layouts = comun.pack().layouts().stream()
                .filter(layout -> layout.rol() == RolLayout.ESTADO_CUENTA)
                .filter(LecturaDeExcel::enExcel)
                .toList();
        if (layouts.size() != 1) {
            throw new LecturaNoValida("El pack común no tiene un único layout del estado de cuenta en Excel");
        }
        return leer(ruta, nombre, layouts.getFirst(), List.of(), comun.pack().parametros(), comun);
    }

    private ResultadoNormalizacion leer(
            String ruta,
            String nombre,
            LayoutDelPack layout,
            List<String> llaves,
            Map<String, Valor> parametros,
            PackDesplegado pack) {
        CamposCanonicos campos = packs.comun()
                .flatMap(comun -> comun.pack().camposCanonicos())
                .orElseThrow(() -> new LecturaNoValida("El pack común no está habilitado"));
        // La cabecera se comprueba en cuanto se lee: un archivo con otra cabecera se rechaza sin leer sus filas
        // (AP-341)
        HojaLeida hoja = hoja(ruta, layout, cabecera -> Normalizer.comprobarCabecera(layout, cabecera));
        return normalizer.normalizar(new Normalizer.Entrada(
                layout,
                campos,
                llaves,
                parametros,
                nombre,
                hoja,
                reglaDeRechazo(pack, campos),
                pack.pack().formulasAVerificar()));
    }

    /** La condición con que el pack dice que el liquidador rechazó un vale: la misma que al registrarlo. */
    private ReglaDeRechazo reglaDeRechazo(PackDesplegado pack, CamposCanonicos campos) {
        return pack.pack()
                .condicionDeRechazo()
                .map(condicion -> ReglaDeRechazo.de(evaluador, condicion, campos.tiposDeExpresion()))
                .orElse(ReglaDeRechazo.NINGUNO);
    }

    /**
     * Las filas pedidas de un archivo tal como llegaron, por nombre de columna y en el orden del archivo, sin las
     * columnas que el layout marca con datos personales (PM-08). Para mostrar las filas observadas o apartadas (AP-276).
     * Una celda más allá de la cabecera se nombra por su posición.
     *
     * @param rol qué insumo es: elige el layout del pack
     * @param pack el pack con que se validó el archivo
     * @return por línea de la hoja, sus celdas
     * @throws LecturaNoValida si el pack no tiene un layout para el archivo o el archivo no se puede leer con él
     */
    public Map<Integer, Map<String, String>> filas(
            String ruta, String nombre, RolLayout rol, PackDesplegado pack, Set<Integer> lineas) {
        LayoutDelPack layout =
                rol == RolLayout.LIQUIDACION_ADQUIRENTE ? layoutDeLiquidacion(pack, nombre) : unicoEnExcel(pack, rol);
        Set<String> personales = layout.campos().stream()
                .filter(LayoutDelPack.CampoDelLayout::datoPersonal)
                .flatMap(campo -> campo.columna().stream())
                .collect(Collectors.toSet());
        HojaLeida hoja = hoja(ruta, layout, cabecera -> {});
        Map<Integer, Map<String, String>> filas = new TreeMap<>();
        for (HojaLeida.Fila fila : hoja.filas()) {
            if (lineas.contains(fila.linea())) {
                Map<String, String> celdas = new LinkedHashMap<>();
                for (int posicion = 0; posicion < fila.celdas().size(); posicion++) {
                    String columna = posicion < hoja.cabecera().size()
                            ? hoja.cabecera().get(posicion)
                            : "Columna " + (posicion + 1);
                    if (!personales.contains(columna)) {
                        celdas.put(columna, fila.celda(posicion));
                    }
                }
                filas.put(fila.linea(), celdas);
            }
        }
        return filas;
    }

    /**
     * Unas columnas del reporte de cuentas por cobrar tal como llegaron, también las que el layout marca con datos
     * personales y por eso no se guardan. Solo para el archivo de pendientes de AX, donde la analista las necesita
     * (AP-401): no se guardan ni se escriben en el registro.
     *
     * @return por línea de la hoja, los valores de esas columnas; una columna que el archivo no trae no está
     * @throws LecturaNoValida si el pack común no tiene un único layout del reporte en Excel, o el archivo no se puede
     *     leer con él
     */
    public Map<Integer, Map<String, String>> columnasDelReporteErp(
            String ruta, PackDesplegado comun, Set<Integer> lineas, Set<String> columnas) {
        HojaLeida hoja = hoja(ruta, unicoEnExcel(comun, RolLayout.PARTIDAS_ABIERTAS), cabecera -> {});
        Map<Integer, Map<String, String>> filas = new HashMap<>();
        for (HojaLeida.Fila fila : hoja.filas()) {
            if (lineas.contains(fila.linea())) {
                Map<String, String> celdas = new HashMap<>();
                for (int posicion = 0; posicion < hoja.cabecera().size(); posicion++) {
                    String columna = hoja.cabecera().get(posicion);
                    if (columnas.contains(columna)) {
                        celdas.put(columna, fila.celda(posicion));
                    }
                }
                filas.put(fila.linea(), celdas);
            }
        }
        return filas;
    }

    private HojaLeida hoja(String ruta, LayoutDelPack layout, Consumer<List<String>> alLeerLaCabecera) {
        try (InputStream contenido = almacen.abrir(ruta)) {
            return esXlsx(layout)
                    ? LectorXlsx.leer(
                            contenido,
                            layout.archivo(),
                            limites.filas(),
                            new LectorXlsx.Limites(
                                    limites.zip().descomprimido(), limites.zip().relacion()),
                            alLeerLaCabecera)
                    : LectorXls.leer(contenido, layout.archivo(), limites.filas(), alLeerLaCabecera);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static LayoutDelPack unicoEnExcel(PackDesplegado pack, RolLayout rol) {
        List<LayoutDelPack> layouts = pack.pack().layouts().stream()
                .filter(layout -> layout.rol() == rol)
                .filter(LecturaDeExcel::enExcel)
                .toList();
        if (layouts.size() != 1) {
            throw new LecturaNoValida("El pack no tiene un único layout en Excel para " + rol.valor());
        }
        return layouts.getFirst();
    }

    /**
     * El layout de liquidación en Excel del pack: el que admite el nombre del archivo o, si hay uno solo, ese. Lo usa
     * también el cálculo, para leer el registro original de cada voucher (AP-188).
     *
     * @throws LecturaNoValida si el pack no tiene un único layout para el archivo
     */
    public static LayoutDelPack layoutDeLiquidacion(PackDesplegado pack, String nombre) {
        List<LayoutDelPack> candidatos = pack.pack().layouts().stream()
                .filter(layout -> layout.rol() == RolLayout.LIQUIDACION_ADQUIRENTE)
                .filter(LecturaDeExcel::enExcel)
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
        throw new LecturaNoValida("El pack no tiene un único layout de liquidación en Excel para el archivo");
    }

    private static boolean enExcel(LayoutDelPack layout) {
        return layout.archivo()
                .formatoDeLectura()
                .filter(FORMATOS_EXCEL::contains)
                .isPresent();
    }

    /** El formato lo dice el layout; el contenido lo comprueba el lector, que rechaza un libro de otro formato. */
    private static boolean esXlsx(LayoutDelPack layout) {
        return layout.archivo().formatoDeLectura().filter(FORMATO_XLSX::equals).isPresent();
    }
}
