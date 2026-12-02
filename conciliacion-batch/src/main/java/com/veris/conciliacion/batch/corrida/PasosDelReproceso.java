package com.veris.conciliacion.batch.corrida;

import com.veris.conciliacion.batch.aplicacion.corrida.AvanceDelPaso;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.CorridaSellada;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.cruce.CruceQueryService;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionService;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionService.ErrorDeReproceso;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.VoucherDeCorrida;
import com.veris.conciliacion.batch.configuracion.PropiedadesCorrida;
import com.veris.conciliacion.core.matching.CruceExacto;
import com.veris.conciliacion.core.matching.ErrorDelVoucher;
import com.veris.conciliacion.core.matching.PartidaCandidata;
import com.veris.conciliacion.core.matching.ResultadoDeCruce;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Conciliado;
import com.veris.conciliacion.core.matching.VoucherACruzar;
import com.veris.conciliacion.core.puertos.ResultadosCorrida;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Lo que hace cada paso del reproceso (RF-044; FLN-07): vuelve a cruzar solo los vales de los errores en reproceso,
 * contra la carga del reporte sellada en la corrida y sin las cuentas por cobrar que ya tienen un cruce, y no toca lo
 * conciliado (CA-038-01). Escribe por el puerto "Resultados de la corrida", en bloques, cada uno en su transacción
 * (DEC-057). La ecuación de control se vuelve a calcular sobre todo el corte (CA-038-02).
 */
@Component
public class PasosDelReproceso {

    private final CorridaService corridas;
    private final CorridaQueryService consultas;
    private final ErrorConciliacionService errores;
    private final VoucherQueryService vouchers;
    private final IngestaQueryService ingesta;
    private final CruceQueryService cruces;
    private final ResultadosCorrida resultados;
    private final PasosDeLaCorrida pasosDeLaCorrida;
    private final PropiedadesCorrida propiedades;
    private final AvanceDelPaso avance;
    private final TransactionTemplate transaccion;

    public PasosDelReproceso(
            CorridaService corridas,
            CorridaQueryService consultas,
            ErrorConciliacionService errores,
            VoucherQueryService vouchers,
            IngestaQueryService ingesta,
            CruceQueryService cruces,
            ResultadosCorrida resultados,
            PasosDeLaCorrida pasosDeLaCorrida,
            PropiedadesCorrida propiedades,
            AvanceDelPaso avance,
            PlatformTransactionManager transacciones) {
        this.corridas = corridas;
        this.consultas = consultas;
        this.errores = errores;
        this.vouchers = vouchers;
        this.ingesta = ingesta;
        this.cruces = cruces;
        this.resultados = resultados;
        this.pasosDeLaCorrida = pasosDeLaCorrida;
        this.propiedades = propiedades;
        this.avance = avance;
        this.transaccion = new TransactionTemplate(transacciones);
    }

    /** {@code PREPARAR}: el pack sellado sigue desplegado y se anota el job. */
    public void preparar(long corridaId, long jobInstanceId) {
        avance.iniciar(1);
        consultas.sellada(corridaId);
        corridas.prepararReproceso(corridaId, jobInstanceId);
        avance.sumar(1);
    }

    /** {@code CRUZAR}: los que cruzan resuelven su error y quedan conciliados. */
    public void cruzar(long corridaId) {
        DatosDelReproceso datos = datos(corridaId);
        List<Conciliado> conciliados = CruceExacto.cruzar(datos.aCruzar(), datos.universo()).stream()
                .filter(Conciliado.class::isInstance)
                .map(Conciliado.class::cast)
                .toList();
        avance.iniciar(conciliados.size());
        enBloques(conciliados, bloque -> resultados.conciliarErrores(corridaId, bloque));
    }

    /**
     * {@code CLASIFICAR}: lo que sigue sin cruzar vuelve a la bandeja con su motivo de ahora y un intento más. Lo que
     * quedara en reproceso sin clasificar vuelve como estaba: ningún error se queda en {@code EN_REPROCESO}.
     */
    public void clasificar(long corridaId) {
        DatosDelReproceso datos = datos(corridaId);
        List<ErrorDelVoucher> siguen = new ArrayList<>();
        for (ResultadoDeCruce resultado : CruceExacto.cruzar(datos.aCruzar(), datos.universo())) {
            ErrorDelVoucher.de(resultado).ifPresent(siguen::add);
        }
        avance.iniciar(siguen.size());
        enBloques(siguen, bloque -> resultados.reabrirErrores(corridaId, bloque));
        errores.liberarReproceso(datos.corteId());
    }

    /** {@code CONTROLAR}: la ecuación de control de todo el corte, igual que en la conciliación. */
    public void controlar(long corridaId) {
        pasosDeLaCorrida.controlar(corridaId, 0);
    }

    private record DatosDelReproceso(long corteId, List<VoucherACruzar> aCruzar, List<PartidaCandidata> universo) {}

    private DatosDelReproceso datos(long corridaId) {
        CorridaSellada corrida = consultas.sellada(corridaId);
        List<String> llaves = corrida.pack().pack().llavesExactas();
        Set<String> cruzadas = cruces.identidadesCruzadas();
        List<PartidaCandidata> universo = ingesta.partidasDeLaCarga(corrida.cargaReporteId(), llaves).stream()
                .filter(partida -> !cruzadas.contains(partida.identidadHash()))
                .toList();
        List<Long> vales = errores.enReproceso(corrida.corteId()).stream()
                .map(ErrorDeReproceso::voucherId)
                .toList();
        List<VoucherACruzar> aCruzar = new ArrayList<>();
        for (VoucherDeCorrida voucher : vouchers.porIds(vales)) {
            if (!voucher.esRechazo()) {
                aCruzar.add(new VoucherACruzar(voucher.id(), PasosDeLaCorrida.llave(voucher, llaves), voucher.valor()));
            }
        }
        return new DatosDelReproceso(corrida.corteId(), aCruzar, universo);
    }

    /** Cada bloque, en su transacción (TRX-04); el avance se anota después de confirmarlo. */
    private <T> void enBloques(List<T> elementos, Consumer<List<T>> accion) {
        for (int desde = 0; desde < elementos.size(); desde += propiedades.bloque()) {
            List<T> bloque = elementos.subList(desde, Math.min(desde + propiedades.bloque(), elementos.size()));
            transaccion.executeWithoutResult(estado -> accion.accept(bloque));
            avance.sumar(bloque.size());
        }
    }
}
