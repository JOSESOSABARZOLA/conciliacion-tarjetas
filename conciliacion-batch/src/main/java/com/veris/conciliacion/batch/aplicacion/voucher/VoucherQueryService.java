package com.veris.conciliacion.batch.aplicacion.voucher;

import com.veris.conciliacion.batch.persistencia.voucher.TransaccionConsultaRepository;
import com.veris.conciliacion.batch.persistencia.voucher.TransaccionConsultaRepository.FilaDeTransaccion;
import com.veris.conciliacion.batch.persistencia.voucher.VoucherRepository;
import com.veris.conciliacion.batch.persistencia.voucher.VoucherRepository.ValeACruzar;
import com.veris.conciliacion.batch.persistencia.voucher.VoucherRepository.VoucherFila;
import com.veris.conciliacion.core.calculation.ValorDepositado;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.control.Recuento;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Consultas de los vouchers, para la corrida y para el panel. Solo lee. */
@Service
public class VoucherQueryService {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, String>> TEXTOS = new TypeReference<>() {};
    /** Cuántos ids van en una consulta, lejos del límite de parámetros de PostgreSQL. */
    private static final int VALES_POR_CONSULTA = 1_000;

    /** Los estados que puede tener un voucher (EST-02), para validar los filtros. */
    public static final Set<String> ESTADOS = Set.of(
            "NORMALIZADA",
            "PROPUESTA_DEBIL",
            "NO_CUADRADA",
            "PENDIENTE_LEGITIMA",
            "CONCILIADA",
            "SOBRANTE",
            "EXPORTADA",
            "CONTABILIZADA",
            "RECHAZADA",
            "ANULADA");

    private final VoucherRepository vouchers;
    private final TransaccionConsultaRepository transacciones;

    public VoucherQueryService(VoucherRepository vouchers, TransaccionConsultaRepository transacciones) {
        this.vouchers = vouchers;
        this.transacciones = transacciones;
    }

    /**
     * Los filtros de las transacciones de un corte.
     *
     * @param estados vacío es «todos»
     * @param texto lo que se busca en el voucher, el lote o la autorización
     */
    public record FiltrosDeTransacciones(Set<String> estados, Optional<String> marca, Optional<String> texto) {}

    /** Los órdenes que admite la lista de transacciones (SCR-006: voucher ascendente al abrir). */
    public enum OrdenDeTransacciones {
        VOUCHER_ASC,
        VOUCHER_DESC,
        LOTE_ASC,
        LOTE_DESC,
        LIQUIDACION_ASC,
        LIQUIDACION_DESC,
        VALOR_ASC,
        VALOR_DESC,
        ESTADO_ASC,
        ESTADO_DESC
    }

    /** Una transacción del corte; los textos son nulos si el archivo del liquidador no los trae. */
    public record TransaccionDelCorte(
            long id,
            String liquidacion,
            String voucher,
            String lote,
            String autorizacion,
            String marca,
            Money valorBruto,
            String estado,
            LocalDate fecha) {}

    public record PaginaDeTransacciones(
            List<TransaccionDelCorte> contenido, int pagina, int tamano, long totalElementos, int totalPaginas) {}

    /** Una página de las transacciones de un corte (OPA-022). */
    @Transactional(readOnly = true)
    public PaginaDeTransacciones delCorte(
            long corteId, FiltrosDeTransacciones filtros, OrdenDeTransacciones orden, int pagina, int tamano) {
        TransaccionConsultaRepository.Filtros sql = filtros(corteId, filtros);
        long total = transacciones.contar(sql);
        List<TransaccionDelCorte> contenido = transacciones
                .pagina(sql, TransaccionConsultaRepository.Orden.valueOf(orden.name()), (long) pagina * tamano, tamano)
                .stream()
                .map(VoucherQueryService::transaccion)
                .toList();
        return new PaginaDeTransacciones(contenido, pagina, tamano, total, (int) ((total + tamano - 1) / tamano));
    }

    /** Todas las transacciones de un corte con los filtros, para exportarlas (OPA-023), por voucher. */
    @Transactional(readOnly = true)
    public List<TransaccionDelCorte> todasDelCorte(long corteId, FiltrosDeTransacciones filtros) {
        return transacciones.todas(filtros(corteId, filtros), TransaccionConsultaRepository.Orden.VOUCHER_ASC).stream()
                .map(VoucherQueryService::transaccion)
                .toList();
    }

    private static TransaccionConsultaRepository.Filtros filtros(long corteId, FiltrosDeTransacciones filtros) {
        return new TransaccionConsultaRepository.Filtros(
                corteId,
                filtros.estados(),
                filtros.marca().orElse(null),
                filtros.texto().orElse(null));
    }

    private static TransaccionDelCorte transaccion(FilaDeTransaccion fila) {
        return new TransaccionDelCorte(
                fila.id(),
                fila.numeroLiquidacion(),
                fila.voucher(),
                fila.lote(),
                fila.autorizacion(),
                fila.marca(),
                Money.exacto(fila.valorBruto()),
                fila.estado(),
                fila.fecha());
    }

    /**
     * Un voucher de una corrida.
     *
     * @param llaves sus llaves de cruce por campo canónico, ya normalizadas
     * @param raw su registro original, por nombre de columna
     */
    public record VoucherDeCorrida(
            long id,
            long archivoId,
            Long liquidacionId,
            long corteId,
            Map<String, String> llaves,
            Money valor,
            boolean esRechazo,
            String estado,
            Map<String, String> raw) {}

    /**
     * Un vale como lo necesita el cruce, sin su registro original.
     *
     * @param llaves sus valores de todo campo que puede ser llave de un nivel, por campo canónico y ya normalizados
     */
    public record ValeDelCruce(long id, Map<String, String> llaves, Money valor, boolean esRechazo) {}

    /**
     * Los vales de unos archivos, para cruzarlos.
     *
     * @param llaves los campos canónicos de las llaves de todos los niveles del liquidador
     * @throws IllegalArgumentException si una llave no es un campo del vale que se pueda comparar
     */
    @Transactional(readOnly = true)
    public List<ValeDelCruce> aCruzarDeLosArchivos(List<Long> archivos, List<String> llaves) {
        comprobar(llaves);
        return vouchers.aCruzarDeLosArchivos(archivos).stream()
                .map(vale -> delCruce(vale, llaves))
                .toList();
    }

    /** Los vales normalizados de unos archivos cuya liquidación pagó el banco: los que cruza la conciliación (AP-293). */
    @Transactional(readOnly = true)
    public List<Long> normalizadosDeLiquidacionesPagadas(List<Long> archivos) {
        return vouchers.normalizadosDeLiquidacionesPagadas(archivos);
    }

    /**
     * Los vales del corte con un cruce débil que nadie confirmó ni rechazó todavía, contados ahora: confirmar o rechazar
     * uno los baja sin otra corrida (AP-327).
     */
    @Transactional(readOnly = true)
    public long propuestasDebilesDelCorte(long corteId) {
        return vouchers.contarDelCorte(corteId, "PROPUESTA_DEBIL");
    }

    /** Los vales del corte que esperan al banco: siguen normalizados (AP-293, D-P3). */
    @Transactional(readOnly = true)
    public long esperandoAlBanco(long corteId) {
        return vouchers.contarDelCorte(corteId, "NORMALIZADA");
    }

    /** La causal de rechazo de unos vales, por su id, para explicarla en su error (AP-280). */
    @Transactional(readOnly = true)
    public Map<Long, String> causalesDeRechazo(List<Long> ids) {
        Map<Long, String> causales = new HashMap<>();
        for (int desde = 0; desde < ids.size(); desde += VALES_POR_CONSULTA) {
            causales.putAll(
                    vouchers.causalesDeRechazo(ids.subList(desde, Math.min(ids.size(), desde + VALES_POR_CONSULTA))));
        }
        return causales;
    }

    /** Unos vales por su id, para cruzarlos; con las mismas llaves que {@link #aCruzarDeLosArchivos}. */
    @Transactional(readOnly = true)
    public List<ValeDelCruce> aCruzarPorIds(List<Long> ids, List<String> llaves) {
        comprobar(llaves);
        return vouchers.aCruzarPorIds(ids).stream()
                .map(vale -> delCruce(vale, llaves))
                .toList();
    }

    private static void comprobar(List<String> llaves) {
        llaves.stream()
                .filter(llave -> !VoucherRepository.LLAVES.containsKey(llave))
                .findFirst()
                .ifPresent(llave -> {
                    throw new IllegalArgumentException("La llave " + llave + " no es un campo del vale que se cruce");
                });
    }

    private static ValeDelCruce delCruce(ValeACruzar vale, List<String> llaves) {
        Map<String, String> delLiquidador = new HashMap<>();
        llaves.forEach(llave -> delLiquidador.put(llave, vale.llaves().get(llave)));
        return new ValeDelCruce(vale.id(), delLiquidador, Money.exacto(vale.valorBruto()), vale.esRechazo());
    }

    @Transactional(readOnly = true)
    public List<VoucherDeCorrida> deLosArchivos(List<Long> archivos) {
        return vouchers.deLosArchivos(archivos).stream()
                .map(VoucherQueryService::deCorrida)
                .toList();
    }

    /** Los vouchers conciliados de un corte que todavía no se exportaron (RB-32). */
    @Transactional(readOnly = true)
    public List<VoucherDeCorrida> conciliadosDelCorte(long corteId) {
        return vouchers.deCorteYEstado(corteId, "CONCILIADA").stream()
                .map(VoucherQueryService::deCorrida)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<VoucherDeCorrida> porIds(List<Long> ids) {
        return vouchers.porIds(ids).stream().map(VoucherQueryService::deCorrida).toList();
    }

    /** Cuántos vouchers de unos archivos hay en cada estado y cuánto suman. */
    @Transactional(readOnly = true)
    public Map<String, Recuento> recuentoPorEstado(List<Long> archivos) {
        Map<String, Recuento> recuentos = new LinkedHashMap<>();
        vouchers.recuentoPorEstado(archivos)
                .forEach(fila ->
                        recuentos.put(fila.estado(), new Recuento(fila.vouchers(), Money.exacto(fila.valor()))));
        return recuentos;
    }

    private static VoucherDeCorrida deCorrida(VoucherFila fila) {
        return new VoucherDeCorrida(
                fila.id(),
                fila.archivoId(),
                fila.liquidacionId(),
                fila.corteId(),
                fila.llaves(),
                Money.exacto(fila.valorBruto()),
                fila.esRechazo(),
                fila.estado(),
                JSON.readValue(fila.raw(), TEXTOS));
    }

    /** Lo que necesita un sobrante de su vale: banco, datos del texto contable (RB-23), valor y estado. */
    public record ValeDelSobrante(
            long id,
            long bancoId,
            String numeroLiquidacion,
            String lote,
            String referencia,
            LocalDate fecha,
            String autorizacion,
            Money valor,
            String estado) {}

    @Transactional(readOnly = true)
    public Map<Long, ValeDelSobrante> paraSobrante(List<Long> ids) {
        Map<Long, ValeDelSobrante> vales = new LinkedHashMap<>();
        vouchers.paraSobrante(ids)
                .forEach(fila -> vales.put(
                        fila.id(),
                        new ValeDelSobrante(
                                fila.id(),
                                fila.bancoId(),
                                fila.numeroLiquidacion(),
                                fila.lote(),
                                fila.referencia(),
                                fila.fecha(),
                                fila.autorizacion(),
                                Money.exacto(fila.valorBruto()),
                                fila.estado())));
        return vales;
    }

    /**
     * Las sumas de los vales de una liquidación sin rechazados ni anulados, como la tabla dinámica de la analista
     * (AP-286). Los importes son los que trae el archivo del liquidador.
     */
    public record SumasDeLiquidacion(
            int vales, Money comision, Money valorPago, Money retencionIva, Money retencionRenta) {

        /** Una liquidación sin vales que sumar: todos sus vales están rechazados o anulados. */
        public static final SumasDeLiquidacion SIN_VALES =
                new SumasDeLiquidacion(0, Money.CERO, Money.CERO, Money.CERO, Money.CERO);

        /** Las sumas de dos liquidaciones juntas: la fila de totales del corte (AP-287). */
        public SumasDeLiquidacion mas(SumasDeLiquidacion otra) {
            return new SumasDeLiquidacion(
                    vales + otra.vales,
                    comision.mas(otra.comision),
                    valorPago.mas(otra.valorPago),
                    retencionIva.mas(otra.retencionIva),
                    retencionRenta.mas(otra.retencionRenta));
        }

        /** La comisión más el valor a pagar: el total de los vales (DIN-14). */
        public Money totalVale() {
            return comision.mas(valorPago);
        }

        /** Lo que el liquidador deposita por la liquidación (DIN-15). */
        public Money depositoEsperado() {
            return ValorDepositado.de(new ValorDepositado.Sumas(valorPago, retencionIva, retencionRenta));
        }
    }

    /**
     * La fecha del vale más antiguo y la del más reciente, tal como las trae el archivo del liquidador, para mostrarlas
     * (AP-442): son fechas de los vales, no se calcula ninguna. El periodo del corte no cambia.
     */
    public record FechasDeLosVales(LocalDate desde, LocalDate hasta) {}

    /** Por corte, las fechas de sus vales sin los anulados; un corte sin vales no aparece. */
    @Transactional(readOnly = true)
    public Map<Long, FechasDeLosVales> fechasPorCorte(Collection<Long> cortes) {
        return deLaBase(transacciones.fechasPorCorte(cortes));
    }

    /** Por liquidación, como {@link #fechasPorCorte}. */
    @Transactional(readOnly = true)
    public Map<Long, FechasDeLosVales> fechasPorLiquidacion(Collection<Long> liquidaciones) {
        return deLaBase(transacciones.fechasPorLiquidacion(liquidaciones));
    }

    private static Map<Long, FechasDeLosVales> deLaBase(Map<Long, TransaccionConsultaRepository.FechasDeVales> fechas) {
        Map<Long, FechasDeLosVales> deLosVales = new LinkedHashMap<>();
        fechas.forEach((id, deLaBase) -> deLosVales.put(id, new FechasDeLosVales(deLaBase.desde(), deLaBase.hasta())));
        return deLosVales;
    }

    /** Por cada liquidación, las sumas de sus vales; una sin vales que sumar no aparece. */
    @Transactional(readOnly = true)
    public Map<Long, SumasDeLiquidacion> sumasPorLiquidacion(List<Long> liquidaciones) {
        Map<Long, SumasDeLiquidacion> sumas = new LinkedHashMap<>();
        vouchers.sumasPorLiquidacion(liquidaciones)
                .forEach((liquidacion, deLaBase) -> sumas.put(
                        liquidacion,
                        new SumasDeLiquidacion(
                                deLaBase.vales(),
                                Money.exacto(deLaBase.comision()),
                                Money.exacto(deLaBase.valorPago()),
                                Money.exacto(deLaBase.retencionIva()),
                                Money.exacto(deLaBase.retencionRenta()))));
        return sumas;
    }
}
