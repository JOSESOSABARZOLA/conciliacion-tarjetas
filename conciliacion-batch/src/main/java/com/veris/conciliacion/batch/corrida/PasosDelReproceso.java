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
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.ValeDelCruce;
import com.veris.conciliacion.batch.configuracion.PropiedadesCorrida;
import com.veris.conciliacion.core.matching.CruceEnCascada;
import com.veris.conciliacion.core.matching.ErrorDelVoucher;
import com.veris.conciliacion.core.matching.NivelDeCruce;
import com.veris.conciliacion.core.matching.PartidaCandidata;
import com.veris.conciliacion.core.matching.ResultadoDeCruce;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Conciliado;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Propuesto;
import com.veris.conciliacion.core.matching.VoucherACruzar;
import com.veris.conciliacion.core.puertos.ResultadosCorrida;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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

    /**
     * {@code CRUZAR}: los que cruzan resuelven su error. Quedan conciliados, o propuestos si su nivel pide confirmación
     * (RB-26).
     */
    public void cruzar(long corridaId) {
        DatosDelReproceso datos = datos(corridaId);
        List<Conciliado> conciliados = new ArrayList<>();
        List<Propuesto> propuestos = new ArrayList<>();
        for (ResultadoDeCruce resultado :
                CruceEnCascada.cruzar(datos.aCruzar(), datos.universo(), datos.niveles(), datos.rechazadas())) {
            if (resultado instanceof Conciliado conciliado) {
                conciliados.add(conciliado);
            } else if (resultado instanceof Propuesto propuesto) {
                propuestos.add(propuesto);
            }
        }
        avance.iniciar(conciliados.size() + propuestos.size());
        enBloques(conciliados, bloque -> resultados.conciliarErrores(corridaId, bloque));
        enBloques(propuestos, bloque -> resultados.proponerErrores(corridaId, bloque));
    }

    /**
     * {@code CLASIFICAR}: lo que sigue sin cruzar vuelve a la bandeja con su motivo de ahora y un intento más. Lo que
     * quedara en reproceso sin clasificar vuelve como estaba: ningún error se queda en {@code EN_REPROCESO}.
     */
    public void clasificar(long corridaId) {
        DatosDelReproceso datos = datos(corridaId);
        List<ErrorDelVoucher> siguen = new ArrayList<>();
        for (ResultadoDeCruce resultado :
                CruceEnCascada.cruzar(datos.aCruzar(), datos.universo(), datos.niveles(), datos.rechazadas())) {
            ErrorDelVoucher.de(resultado, datos.niveles()).ifPresent(siguen::add);
        }
        avance.iniciar(siguen.size());
        enBloques(siguen, bloque -> resultados.reabrirErrores(corridaId, bloque));
        errores.liberarReproceso(datos.corteId());
    }

    /** {@code CONTROLAR}: la ecuación de control de todo el corte, igual que en la conciliación. */
    public void controlar(long corridaId) {
        pasosDeLaCorrida.controlar(corridaId, 0);
    }

    /** @param rechazadas por vale, las cuentas por cobrar con las que una persona rechazó cruzarlo (AP-264) */
    private record DatosDelReproceso(
            long corteId,
            List<NivelDeCruce> niveles,
            List<VoucherACruzar> aCruzar,
            List<PartidaCandidata> universo,
            Map<Long, Set<String>> rechazadas) {}

    private DatosDelReproceso datos(long corridaId) {
        CorridaSellada corrida = consultas.sellada(corridaId);
        List<NivelDeCruce> niveles = corrida.pack().pack().nivelesDeCruce();
        List<String> llaves = corrida.pack().pack().llavesDeCruce();
        Set<String> cruzadas = cruces.identidadesCruzadas(corrida.cargaReporteId());
        List<PartidaCandidata> universo = ingesta.partidasDeLaCarga(corrida.cargaReporteId(), llaves).stream()
                .filter(partida -> !cruzadas.contains(partida.identidadHash()))
                .toList();
        List<Long> vales = errores.enReproceso(corrida.corteId()).stream()
                .map(ErrorDeReproceso::voucherId)
                .toList();
        List<VoucherACruzar> aCruzar = new ArrayList<>();
        for (ValeDelCruce vale : vouchers.aCruzarPorIds(vales, llaves)) {
            if (!vale.esRechazo()) {
                aCruzar.add(new VoucherACruzar(vale.id(), vale.llaves(), vale.valor()));
            }
        }
        return new DatosDelReproceso(corrida.corteId(), niveles, aCruzar, universo, cruces.rechazadosDe(vales));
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
