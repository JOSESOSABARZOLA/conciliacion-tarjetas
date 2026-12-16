package com.veris.conciliacion.batch.aplicacion.voucher;

import com.veris.conciliacion.batch.aplicacion.ingesta.ColumnasNormalizadas;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.ArchivoParaNormalizar;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.persistencia.compartido.ParticionesMensuales;
import com.veris.conciliacion.batch.persistencia.compartido.ReintentoAnteInterbloqueo;
import com.veris.conciliacion.batch.persistencia.voucher.VoucherRepository;
import com.veris.conciliacion.batch.persistencia.voucher.VoucherRepository.VoucherNuevo;
import com.veris.conciliacion.core.calculation.ReglaDeRechazo;
import com.veris.conciliacion.core.canonical.CamposCanonicos;
import com.veris.conciliacion.core.parsing.ResultadoNormalizacion;
import com.veris.conciliacion.core.parsing.ResultadoNormalizacion.VoucherNormalizado;
import com.veris.conciliacion.core.puertos.EvaluadorExpresiones;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * El dueño de la creación de {@code transacciones_canonicas} (CMP-NOR): escribe lo normalizado de un archivo, con sus
 * liquidaciones, en una sola transacción (AP-189). El paso de normalización no usa la persistencia (DEC-057).
 */
@Service
public class VoucherService {

    /** Lo que dejó la normalización de un archivo. */
    public record Normalizado(int vouchers, int liquidaciones, int sinColumnasObligatorias) {}

    private static final String FECHA = "fecha_transaccion";
    private static final String VALOR = "valor_bruto";
    private static final String CAMPO_VALOR = "valor_total";

    private final VoucherRepository vouchers;
    private final ParticionesMensuales particiones;
    private final LiquidacionService liquidaciones;
    private final IngestaService ingesta;
    private final BankPackQueryService packs;
    private final EvaluadorExpresiones evaluador;
    private final ReintentoAnteInterbloqueo reintento;
    private final TransactionTemplate transaccion;

    public VoucherService(
            VoucherRepository vouchers,
            ParticionesMensuales particiones,
            LiquidacionService liquidaciones,
            IngestaService ingesta,
            BankPackQueryService packs,
            EvaluadorExpresiones evaluador,
            ReintentoAnteInterbloqueo reintento,
            PlatformTransactionManager transacciones) {
        this.vouchers = vouchers;
        this.particiones = particiones;
        this.liquidaciones = liquidaciones;
        this.ingesta = ingesta;
        this.packs = packs;
        this.evaluador = evaluador;
        this.reintento = reintento;
        this.transaccion = new TransactionTemplate(transacciones);
    }

    /**
     * Crea las particiones de los meses de los vouchers de un archivo, cada una en su transacción, antes de registrarlos
     * (HV-12): se llama sin transacción abierta, antes de {@link #registrarNormalizacion}.
     */
    public void prepararParticiones(ResultadoNormalizacion resultado) {
        CamposCanonicos campos = camposCanonicos();
        List<LocalDate> fechas = new ArrayList<>();
        for (VoucherNormalizado voucher : resultado.vouchers()) {
            if (columnas(voucher, campos).get(FECHA) instanceof LocalDate fecha) {
                fechas.add(fecha);
            }
        }
        particiones.asegurar(ParticionesMensuales.Tabla.TRANSACCIONES_CANONICAS, fechas);
    }

    /**
     * Registra las liquidaciones y los vouchers de un archivo y anota sus totales. Un voucher sin fecha o sin valor,
     * que el modelo exige, no se inserta: queda contado en el resumen. Un voucher que cumple la condición de rechazo
     * del pack queda marcado como rechazo del liquidador, y el cruce lo aparta (AP-191, decisión 2).
     *
     * <p>Todo va en una sola transacción, que se abre aquí: se llama sin transacción abierta. Empieza pidiendo el turno de
     * escritura, para que nadie cree una partición mientras registra, y se repite si PostgreSQL la aborta por un
     * interbloqueo (AP-383).
     */
    public Normalizado registrarNormalizacion(ArchivoParaNormalizar archivo, ResultadoNormalizacion resultado) {
        return reintento.ejecutar(
                "Registrar los vales del archivo " + archivo.archivoId(),
                () -> Objects.requireNonNull(transaccion.execute(estado -> registrar(archivo, resultado))));
    }

    private Normalizado registrar(ArchivoParaNormalizar archivo, ResultadoNormalizacion resultado) {
        particiones.turnoParaEscribir();
        CamposCanonicos campos = camposCanonicos();
        ReglaDeRechazo rechazo = reglaDeRechazo(archivo.bankPackId(), campos);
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
                    rechazo.esRechazo(voucher.campos()),
                    voucher.hashLinea(),
                    ColumnasNormalizadas.json(voucher.raw()),
                    ColumnasNormalizadas.json(voucher.valoresOriginales())));
        }
        Set<LocalDate> meses = new TreeSet<>();
        nuevos.forEach(nuevo -> meses.add(((LocalDate) nuevo.columnas().get(FECHA)).withDayOfMonth(1)));
        // Ya las creó prepararParticiones: si falta alguna, se crea aquí, como antes de HV-12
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

    private CamposCanonicos camposCanonicos() {
        return packs.comun()
                .flatMap(comun -> comun.pack().camposCanonicos())
                .orElseThrow(() -> new IllegalStateException("El pack común no está habilitado"));
    }

    private ReglaDeRechazo reglaDeRechazo(long bankPackId, CamposCanonicos campos) {
        return packs.porId(bankPackId)
                .flatMap(pack -> pack.pack().condicionDeRechazo())
                .map(condicion -> ReglaDeRechazo.de(evaluador, condicion, campos.tiposDeExpresion()))
                .orElse(ReglaDeRechazo.NINGUNO);
    }

    /** Los campos canónicos del voucher, en la columna del modelo que les toca (campos-canonicos.yaml). */
    private static Map<String, Object> columnas(VoucherNormalizado voucher, CamposCanonicos campos) {
        Map<String, Object> columnas = new LinkedHashMap<>();
        voucher.campos().forEach((campo, valor) -> {
            String columna = campos.columnaFisica(campo);
            if (VoucherRepository.COLUMNAS_CANONICAS.contains(columna)) {
                columnas.put(columna, ColumnasNormalizadas.comoColumna(valor));
            }
        });
        return columnas;
    }
}
