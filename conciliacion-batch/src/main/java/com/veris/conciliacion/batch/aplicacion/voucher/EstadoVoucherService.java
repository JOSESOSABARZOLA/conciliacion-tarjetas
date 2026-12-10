package com.veris.conciliacion.batch.aplicacion.voucher;

import com.veris.conciliacion.batch.persistencia.voucher.VoucherRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El único que cambia {@code transacciones_canonicas.estado} (COMPONENT_CATALOG §5), con las transiciones de EST-02
 * que hacen falta hoy: de normalizado a conciliado, propuesto, no cuadrado o rechazado por el liquidador. Un voucher
 * que ya no está normalizado no cambia, así que repetir un paso de la corrida no cambia nada.
 */
@Service
public class EstadoVoucherService {

    private static final String NORMALIZADA = "NORMALIZADA";

    private static final String PROPUESTA_DEBIL = "PROPUESTA_DEBIL";

    private final VoucherRepository vouchers;

    public EstadoVoucherService(VoucherRepository vouchers) {
        this.vouchers = vouchers;
    }

    @Transactional
    public int conciliar(List<Long> ids) {
        return vouchers.cambiarEstado(ids, NORMALIZADA, "CONCILIADA");
    }

    /** Los que cruzaron en un reproceso (RF-044): de error a conciliados. */
    @Transactional
    public int conciliarErrores(List<Long> ids) {
        return vouchers.cambiarEstado(ids, "NO_CUADRADA", "CONCILIADA");
    }

    /** Los que cruzaron con un nivel que pide confirmación: esperan a una persona (RB-26; EST-02). */
    @Transactional
    public int proponer(List<Long> ids) {
        return vouchers.cambiarEstado(ids, NORMALIZADA, PROPUESTA_DEBIL);
    }

    /** Lo mismo en un reproceso (RF-044): de error a propuesta. */
    @Transactional
    public int proponerErrores(List<Long> ids) {
        return vouchers.cambiarEstado(ids, "NO_CUADRADA", PROPUESTA_DEBIL);
    }

    /** El vale de una propuesta que una persona confirmó, o que cruzó a mano con otra candidata (CA-020-02). */
    @Transactional
    public int conciliarPropuesta(List<Long> ids) {
        return vouchers.cambiarEstado(ids, PROPUESTA_DEBIL, "CONCILIADA");
    }

    /** El vale de una propuesta que una persona rechazó: vuelve a estar sin cuadrar (OPA-033). */
    @Transactional
    public int rechazarPropuesta(List<Long> ids) {
        return vouchers.cambiarEstado(ids, PROPUESTA_DEBIL, "NO_CUADRADA");
    }

    @Transactional
    public int noCuadrar(List<Long> ids) {
        return vouchers.cambiarEstado(ids, NORMALIZADA, "NO_CUADRADA");
    }

    /** Un vale sin cuadrar que se declara sobrante (RF-046; AP-225). */
    @Transactional
    public int declararSobrante(List<Long> ids) {
        return vouchers.cambiarEstado(ids, "NO_CUADRADA", "SOBRANTE");
    }

    /** Un sobrante devuelto a errores vuelve a estar sin cuadrar (AP-028; AP-225). */
    @Transactional
    public int devolverAErrores(List<Long> ids) {
        return vouchers.cambiarEstado(ids, "SOBRANTE", "NO_CUADRADA");
    }

    /** Los conciliados que entran en un archivo al ERP (EST-02). */
    @Transactional
    public int exportar(List<Long> ids) {
        return vouchers.cambiarEstado(ids, "CONCILIADA", "EXPORTADA");
    }

    /** Los vales de un archivo que el ERP contabilizó (EST-02; AP-228). */
    @Transactional
    public int contabilizar(List<Long> ids) {
        return vouchers.cambiarEstado(ids, "EXPORTADA", "CONTABILIZADA");
    }

    /** Los vales de un archivo anulado vuelven a estar por exportar (AP-228). */
    @Transactional
    public int devolverAConciliados(List<Long> ids) {
        return vouchers.cambiarEstado(ids, "EXPORTADA", "CONCILIADA");
    }

    /**
     * Los vales de archivos anulados (AP-321). Solo puede haberlos de una preparación que no terminó: lo que usó una
     * corrida completada no se anula.
     */
    @Transactional
    public int anularDeArchivos(List<Long> archivos) {
        return vouchers.anularDeArchivos(archivos);
    }

    /** Solo los que el liquidador rechazó: el modelo exige {@code es_rechazo} ({@code ck_tc_rechazada}). */
    @Transactional
    public int rechazar(List<Long> ids) {
        return vouchers.cambiarEstado(ids, NORMALIZADA, "RECHAZADA");
    }
}
