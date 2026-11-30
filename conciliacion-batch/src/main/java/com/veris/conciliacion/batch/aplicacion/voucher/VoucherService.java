package com.veris.conciliacion.batch.aplicacion.voucher;

import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.ArchivoParaNormalizar;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.persistencia.voucher.VoucherRepository;
import com.veris.conciliacion.batch.persistencia.voucher.VoucherRepository.VoucherNuevo;
import com.veris.conciliacion.core.canonical.CamposCanonicos;
import com.veris.conciliacion.core.expresiones.Valor;
import com.veris.conciliacion.core.parsing.ResultadoNormalizacion;
import com.veris.conciliacion.core.parsing.ResultadoNormalizacion.VoucherNormalizado;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * El dueño de la creación de {@code transacciones_canonicas} (CMP-NOR): escribe lo normalizado de un archivo, con sus
 * liquidaciones, en una sola transacción (AP-189). El paso de normalización no usa la persistencia (DEC-057).
 */
@Service
public class VoucherService {

    /** Lo que dejó la normalización de un archivo. */
    public record Normalizado(int vouchers, int liquidaciones, int sinColumnasObligatorias) {}

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String FECHA = "fecha_transaccion";
    private static final String VALOR = "valor_bruto";
    private static final String CAMPO_VALOR = "valor_total";
    private static final char NULO = '\u0000';

    private final VoucherRepository vouchers;
    private final LiquidacionService liquidaciones;
    private final IngestaService ingesta;
    private final BankPackQueryService packs;

    public VoucherService(
            VoucherRepository vouchers,
            LiquidacionService liquidaciones,
            IngestaService ingesta,
            BankPackQueryService packs) {
        this.vouchers = vouchers;
        this.liquidaciones = liquidaciones;
        this.ingesta = ingesta;
        this.packs = packs;
    }

    /**
     * Registra las liquidaciones y los vouchers de un archivo y anota sus totales. Un voucher sin fecha o sin valor,
     * que el modelo exige, no se inserta: queda contado en el resumen.
     */
    @Transactional
    public Normalizado registrarNormalizacion(ArchivoParaNormalizar archivo, ResultadoNormalizacion resultado) {
        CamposCanonicos campos = packs.comun()
                .flatMap(comun -> comun.pack().camposCanonicos())
                .orElseThrow(() -> new IllegalStateException("El pack común no está habilitado"));
        Map<List<String>, Long> idsDeLiquidacion = liquidaciones.registrar(
                new LiquidacionService.Destino(
                        archivo.bancoId(), archivo.archivoId(), archivo.corteId(), archivo.finDelCorte()),
                resultado.liquidaciones());
        List<VoucherNuevo> nuevos = new ArrayList<>();
        int sinColumnas = 0;
        for (VoucherNormalizado voucher : resultado.vouchers()) {
            Map<String, Object> columnas = columnas(voucher, campos);
            if (columnas.get(FECHA) == null || columnas.get(VALOR) == null) {
                sinColumnas++;
                continue;
            }
            Long liquidacionId = idsDeLiquidacion.get(
                    LiquidacionService.clave(voucher.texto("numero_liquidacion").orElse(""), voucher.texto("marca")));
            nuevos.add(new VoucherNuevo(
                    archivo.archivoId(),
                    archivo.bancoId(),
                    liquidacionId,
                    archivo.corteId(),
                    archivo.bankPackId(),
                    voucher.linea(),
                    columnas,
                    voucher.hashLinea(),
                    json(voucher.raw()),
                    voucher.valoresOriginales().isEmpty() ? null : json(voucher.valoresOriginales())));
        }
        Set<LocalDate> meses = new TreeSet<>();
        nuevos.forEach(nuevo -> meses.add(((LocalDate) nuevo.columnas().get(FECHA)).withDayOfMonth(1)));
        vouchers.asegurarParticiones(meses);
        vouchers.insertar(nuevos);
        int registrados = vouchers.contarDelArchivo(archivo.archivoId());
        Map<String, Object> resumen = new LinkedHashMap<>();
        resumen.put("vouchers", registrados);
        resumen.put("liquidaciones", idsDeLiquidacion.size());
        resumen.put("sin_fecha_o_valor", sinColumnas);
        ingesta.anotarNormalizacion(
                archivo.archivoId(), registrados, resultado.total(CAMPO_VALOR).valor(), resumen);
        return new Normalizado(registrados, idsDeLiquidacion.size(), sinColumnas);
    }

    /** Los campos canónicos del voucher, en la columna del modelo que les toca (campos-canonicos.yaml). */
    private static Map<String, Object> columnas(VoucherNormalizado voucher, CamposCanonicos campos) {
        Map<String, Object> columnas = new LinkedHashMap<>();
        voucher.campos().forEach((campo, valor) -> {
            String columna = campos.columnaFisica(campo);
            if (VoucherRepository.COLUMNAS_CANONICAS.contains(columna)) {
                columnas.put(columna, comoColumna(valor));
            }
        });
        return columnas;
    }

    private static Object comoColumna(Valor valor) {
        return switch (valor) {
            case Valor.Texto texto -> texto.valor();
            case Valor.Numero numero -> numero.valor();
            case Valor.Fecha fecha -> fecha.valor();
            case Valor.Booleano booleano -> Boolean.toString(booleano.valor());
            case Valor.Lista lista -> lista.toString();
            case Valor.Nulo nulo -> null;
        };
    }

    /** JSON para una columna JSONB, que no admite el carácter nulo (HMD-18). */
    private static String json(Map<String, String> valores) {
        Map<String, String> limpios = new LinkedHashMap<>();
        valores.forEach((clave, valor) -> limpios.put(clave, valor.replace(Character.toString(NULO), "")));
        return JSON.writeValueAsString(limpios);
    }
}
