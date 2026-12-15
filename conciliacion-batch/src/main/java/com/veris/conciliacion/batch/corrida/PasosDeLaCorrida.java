package com.veris.conciliacion.batch.corrida;

import com.veris.conciliacion.batch.aplicacion.corrida.AvanceDelPaso;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.CorridaSellada;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.cruce.CruceQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.ArchivoParaNormalizar;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.TotalesDeclarados;
import com.veris.conciliacion.batch.aplicacion.ingesta.LecturaDeExcel;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.ValeDelCruce;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.VoucherDeCorrida;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherService;
import com.veris.conciliacion.batch.configuracion.PropiedadesCorrida;
import com.veris.conciliacion.core.calculation.CalculosDelArchivo;
import com.veris.conciliacion.core.calculation.CatalogoDeCausales;
import com.veris.conciliacion.core.calculation.CausalExplicada;
import com.veris.conciliacion.core.calculation.VerificacionDeFormulas;
import com.veris.conciliacion.core.canonical.CamposCanonicos;
import com.veris.conciliacion.core.control.EcuacionDeControl;
import com.veris.conciliacion.core.control.Recuento;
import com.veris.conciliacion.core.control.TerminoDeControl;
import com.veris.conciliacion.core.expresiones.Valor;
import com.veris.conciliacion.core.matching.CruceEnCascada;
import com.veris.conciliacion.core.matching.ErrorDelVoucher;
import com.veris.conciliacion.core.matching.NivelDeCruce;
import com.veris.conciliacion.core.matching.PartidaCandidata;
import com.veris.conciliacion.core.matching.ResultadoDeCruce;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Conciliado;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Propuesto;
import com.veris.conciliacion.core.matching.VoucherACruzar;
import com.veris.conciliacion.core.pack.LayoutDelPack;
import com.veris.conciliacion.core.parsing.Normalizer;
import com.veris.conciliacion.core.parsing.ResultadoNormalizacion;
import com.veris.conciliacion.core.puertos.EvaluadorExpresiones;
import com.veris.conciliacion.core.puertos.ResultadosCorrida;
import com.veris.conciliacion.core.puertos.ResultadosCorrida.CalculosDeUnVoucher;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Lo que hace cada paso del job de conciliación (BACKEND_COMPONENT_DESIGN §7.1; AP-191). Los pasos leen con los
 * servicios de consulta de cada dueño y escriben con el puerto "Resultados de la corrida", en bloques de
 * {@code CONCILIACION_CORRIDA_BLOQUE} vales, cada uno en su transacción (TRX-04; DEC-057). Cada paso se puede repetir
 * sin duplicar nada: un paso que falla deja la corrida {@code FALLIDA} y otra corrida del corte la retoma.
 *
 * <p>Cada paso anota su avance (AP-221): {@code PREPARAR} y {@code CONTROLAR} son una sola unidad; {@code NORMALIZAR}
 * cuenta archivos, porque los registros de un archivo solo se conocen al leerlo; los demás cuentan lo que escriben.
 */
@Component
public class PasosDeLaCorrida {

    private static final Logger LOG = LoggerFactory.getLogger(PasosDeLaCorrida.class);

    /** Lo que el cálculo lee del registro original de cada vale (AP-188): el modelo no lo tiene en columnas. */
    private static final Set<String> CAMPOS_DEL_CALCULO =
            Set.of("valor_total", "valor_pago", "comision", "iva", "retencion_renta");

    /**
     * El término de la ecuación de cada estado del vale (EST-02). Un vale que sigue normalizado espera al banco: en la
     * preparación, todos los válidos; en la conciliación, los de liquidaciones que el banco no pagó (AP-293).
     */
    private static final Map<String, TerminoDeControl> TERMINO_DEL_ESTADO = Map.of(
            "NORMALIZADA", TerminoDeControl.ESPERANDO_BANCO,
            "CONCILIADA", TerminoDeControl.CONCILIADAS,
            "PENDIENTE_LEGITIMA", TerminoDeControl.PENDIENTES_LEGITIMAS,
            "PROPUESTA_DEBIL", TerminoDeControl.PROPUESTAS_DEBILES,
            "NO_CUADRADA", TerminoDeControl.ERRORES_ABIERTOS,
            "RECHAZADA", TerminoDeControl.RECHAZADAS,
            "SOBRANTE", TerminoDeControl.SOBRANTES);

    private final CorridaService corridas;
    private final CorridaQueryService consultas;
    private final CorteQueryService cortes;
    private final IngestaQueryService ingesta;
    private final VoucherQueryService vouchers;
    private final VoucherService normalizacion;
    private final LecturaDeExcel lectura;
    private final CruceQueryService cruces;
    private final BankPackQueryService packs;
    private final ResultadosCorrida resultados;
    private final EvaluadorExpresiones evaluador;
    private final PropiedadesCorrida propiedades;
    private final AvanceDelPaso avance;
    private final TransactionTemplate transaccion;

    public PasosDeLaCorrida(
            CorridaService corridas,
            CorridaQueryService consultas,
            CorteQueryService cortes,
            IngestaQueryService ingesta,
            VoucherQueryService vouchers,
            VoucherService normalizacion,
            LecturaDeExcel lectura,
            CruceQueryService cruces,
            BankPackQueryService packs,
            ResultadosCorrida resultados,
            EvaluadorExpresiones evaluador,
            PropiedadesCorrida propiedades,
            AvanceDelPaso avance,
            PlatformTransactionManager transacciones) {
        this.corridas = corridas;
        this.consultas = consultas;
        this.cortes = cortes;
        this.ingesta = ingesta;
        this.vouchers = vouchers;
        this.normalizacion = normalizacion;
        this.lectura = lectura;
        this.cruces = cruces;
        this.packs = packs;
        this.resultados = resultados;
        this.evaluador = evaluador;
        this.propiedades = propiedades;
        this.avance = avance;
        this.transaccion = new TransactionTemplate(transacciones);
    }

    /**
     * {@code PREPARAR} de la conciliación (etapa 3): el pack sellado sigue desplegado y se anota el job. Los insumos ya
     * están procesados desde la preparación y no se vuelven a leer (AP-293).
     */
    public void anotarJob(long corridaId, long jobInstanceId) {
        avance.iniciar(1);
        consultas.sellada(corridaId);
        corridas.anotarJob(corridaId, jobInstanceId);
        avance.sumar(1);
    }

    /** {@code PREPARAR} de la preparación: el pack sellado sigue desplegado, se anota el job y los insumos pasan a procesando. */
    public void preparar(long corridaId, long jobInstanceId) {
        avance.iniciar(1);
        consultas.sellada(corridaId);
        corridas.preparar(corridaId, jobInstanceId);
        avance.sumar(1);
    }

    /**
     * {@code NORMALIZAR}: cada insumo que todavía no se normalizó, en una transacción por archivo (AP-189), con el pack
     * con que se validó.
     *
     * @return cuántos vouchers se registraron
     */
    public int normalizar(long corridaId) {
        CorridaSellada corrida = consultas.sellada(corridaId);
        List<ArchivoParaNormalizar> archivos = new ArrayList<>();
        for (long insumo : corrida.insumos()) {
            archivos.addAll(ingesta.paraNormalizar(insumo));
        }
        avance.iniciar(archivos.size());
        int registrados = 0;
        for (ArchivoParaNormalizar archivo : archivos) {
            if (archivo.bankPackId() != corrida.pack().bankPackId()) {
                throw new IllegalStateException("El archivo " + archivo.archivoId() + " se validó con el pack "
                        + archivo.bankPackId() + " y la corrida se selló con el "
                        + corrida.pack().bankPackId());
            }
            ResultadoNormalizacion resultado =
                    lectura.liquidacion(archivo.rutaAlmacen(), archivo.nombre(), corrida.pack());
            normalizacion.prepararParticiones(resultado);
            registrados +=
                    normalizacion.registrarNormalizacion(archivo, resultado).vouchers();
            avance.sumar(1);
        }
        return registrados;
    }

    /**
     * Separa los rechazos del liquidador al preparar el corte (AP-293): quedan rechazados y en la bandeja con su causal,
     * como los apartaba la conciliación (DEC-008 §2.4). Va al final de {@code NORMALIZAR}, sin anotar avance: son pocos.
     * Repetirlo no cambia nada.
     *
     * @return cuántos vales rechazó el liquidador
     */
    public int separarRechazos(long corridaId) {
        CorridaSellada corrida = consultas.sellada(corridaId);
        List<Long> rechazados =
                vouchers
                        .aCruzarDeLosArchivos(
                                corrida.insumos(), corrida.pack().pack().llavesDeCruce())
                        .stream()
                        .filter(ValeDelCruce::esRechazo)
                        .map(ValeDelCruce::id)
                        .toList();
        Optional<CatalogoDeCausales> catalogo = corrida.pack().pack().catalogoDeCausales();
        Map<Long, String> causales = vouchers.causalesDeRechazo(rechazados);
        List<ErrorDelVoucher> errores = rechazados.stream()
                .map(vale -> ErrorDelVoucher.rechazo(vale, CausalExplicada.de(causales.get(vale), catalogo)))
                .toList();
        enBloquesSinAvance(rechazados, bloque -> resultados.apartarRechazos(corridaId, bloque));
        enBloquesSinAvance(errores, bloque -> resultados.registrarErrores(corridaId, bloque));
        return rechazados.size();
    }

    /**
     * {@code CRUZAR}: concilia los cruces de los niveles que concilian solos y deja propuestos los de los niveles que
     * piden confirmación (RB-26; AP-261). Solo cruza los vales de liquidaciones que el banco ya pagó (AP-293, D-O2): los
     * rechazos del liquidador ya los separó la preparación.
     */
    public void cruzar(long corridaId) {
        DatosDelCruce datos = datosDelCruce(corridaId);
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
        enBloques(conciliados, bloque -> resultados.conciliar(corridaId, bloque));
        enBloques(propuestos, bloque -> resultados.proponer(corridaId, bloque));
    }

    /**
     * {@code CALCULAR}: la comisión, el IVA y la renta que trae el archivo, desde el registro original, y las fórmulas
     * del pack (AP-191, decisión 5). El vale que no cumple alguna va a la bandeja con el motivo
     * {@code FORMULA_INCUMPLIDA} y deja de esperar al banco: no cruzará con AX, aunque sus cálculos sí sumen en lo que
     * paga el banco (AP-293, D-P2 a). Se puede repetir: un vale tiene un solo error abierto.
     *
     * @return cuántos vales no cumplen alguna fórmula, incluidos los rechazados
     */
    public int calcular(long corridaId) {
        CorridaSellada corrida = consultas.sellada(corridaId);
        CamposCanonicos campos = camposCanonicos();
        VerificacionDeFormulas formulas = new VerificacionDeFormulas(
                evaluador, corrida.pack().pack().formulasAVerificar(), campos.tiposDeExpresion());
        Map<Long, LayoutDelPack> layouts = new HashMap<>();
        ingesta.nombres(corrida.insumos())
                .forEach((archivo, nombre) ->
                        layouts.put(archivo, LecturaDeExcel.layoutDeLiquidacion(corrida.pack(), nombre)));
        List<CalculosDeUnVoucher> calculos = new ArrayList<>();
        List<ErrorDelVoucher> errores = new ArrayList<>();
        int incumplidas = 0;
        for (VoucherDeCorrida voucher : vouchers.deLosArchivos(corrida.insumos())) {
            Map<String, Valor> delRegistro = Normalizer.camposDelRegistro(
                    layouts.get(voucher.archivoId()), campos, voucher.raw(), CAMPOS_DEL_CALCULO);
            calculos.add(new CalculosDeUnVoucher(voucher.id(), CalculosDelArchivo.de(delRegistro, voucher.valor())));
            List<String> deEste = formulas.incumplidas(delRegistro);
            if (!deEste.isEmpty()) {
                incumplidas++;
                // El rechazo del liquidador ya tiene su error; los demás van a la bandeja y no cruzan con AX (D-P2 a)
                if (!voucher.esRechazo()) {
                    errores.add(ErrorDelVoucher.formulaIncumplida(voucher.id(), deEste));
                }
            }
        }
        avance.iniciar(calculos.size());
        enBloques(calculos, bloque -> resultados.registrarCalculos(corridaId, bloque));
        enBloquesSinAvance(errores, bloque -> resultados.registrarErrores(corridaId, bloque));
        if (incumplidas > 0) {
            LOG.error(
                    "ALERTA: en la corrida {}, {} vales no cumplen las fórmulas del pack (DIN-14)",
                    corridaId,
                    incumplidas);
        }
        return incumplidas;
    }

    /**
     * {@code CLASIFICAR}: lo no cruzado, con su motivo (HU-036); el cruce se repite igual porque ve los mismos vales y las
     * mismas cuentas por cobrar que {@code CRUZAR}.
     */
    public void clasificar(long corridaId) {
        DatosDelCruce datos = datosDelCruce(corridaId);
        List<ErrorDelVoucher> errores = new ArrayList<>();
        for (ResultadoDeCruce resultado :
                CruceEnCascada.cruzar(datos.aCruzar(), datos.universo(), datos.niveles(), datos.rechazadas())) {
            ErrorDelVoucher.de(resultado, datos.niveles()).ifPresent(errores::add);
        }
        avance.iniciar(errores.size());
        enBloques(errores, bloque -> resultados.registrarErrores(corridaId, bloque));
    }

    /**
     * {@code CONTROLAR}: la ecuación de control con lo que declara el archivo del banco (AP-191, decisión 6) y cada
     * término por el estado de sus vales; la corrida queda completada.
     *
     * @param formulasIncumplidas lo que contó {@code CALCULAR}
     */
    public void controlar(long corridaId, int formulasIncumplidas) {
        avance.iniciar(1);
        CorridaSellada corrida = consultas.sellada(corridaId);
        List<String> avisos = new ArrayList<>();
        Map<TerminoDeControl, Recuento> terminos = new EnumMap<>(TerminoDeControl.class);
        vouchers.recuentoPorEstado(corrida.insumos()).forEach((estado, recuento) -> {
            TerminoDeControl termino = TERMINO_DEL_ESTADO.get(estado);
            if (termino == null) {
                avisos.add(recuento.conteo() + " vales quedaron " + estado + " y no suman en ningún término");
            } else {
                terminos.merge(termino, recuento, Recuento::mas);
            }
        });
        ingesta.revalidadosEn(corridaId, corrida.insumos()).forEach(revalidado -> avisos.add(revalidado.aviso()));
        TotalesDeclarados declarados = ingesta.declarados(corrida.insumos());
        if (!declarados.sinDeclarar().isEmpty()) {
            avisos.add("Los archivos " + declarados.sinDeclarar() + " no tienen el total declarado por el banco");
        }
        if (formulasIncumplidas > 0) {
            avisos.add(formulasIncumplidas + " vales no cumplen las fórmulas del pack (DIN-14)");
        }
        Optional.ofNullable(corrida.cargaReporteId())
                .flatMap(ingesta::cargaDelReporte)
                .ifPresent(carga -> cortes.porId(corrida.corteId())
                        .ifPresent(corte -> avisos.addAll(CorridaService.avisosDeLaCarga(carga, corte))));
        corridas.completar(
                corridaId, EcuacionDeControl.calcular(terminos, declarados.excluidas(), declarados.total()), avisos);
        avance.sumar(1);
    }

    /**
     * Lo que necesitan {@code CRUZAR} y {@code CLASIFICAR}, leído igual las dos veces (AP-293): los niveles del pack
     * sellado; los vales normalizados de liquidaciones pagadas, más los que esta corrida ya cruzó o propuso; y las
     * cuentas por cobrar de la carga sellada que no cruzó otra corrida ni una persona (DEC-006). Así, una conciliación
     * que llega después de otro estado de cuenta solo cruza lo que el banco acaba de pagar y no toca lo ya conciliado.
     */
    private DatosDelCruce datosDelCruce(long corridaId) {
        CorridaSellada corrida = consultas.sellada(corridaId);
        long carga = Objects.requireNonNull(corrida.cargaReporteId(), "La conciliación lleva el reporte del ERP");
        List<NivelDeCruce> niveles = corrida.pack().pack().nivelesDeCruce();
        List<String> llaves = corrida.pack().pack().llavesDeCruce();
        Set<String> cruzadas = cruces.identidadesCruzadasPorOtrasCorridas(carga, corridaId);
        List<PartidaCandidata> universo = ingesta.partidasDeLaCarga(carga, llaves).stream()
                .filter(partida -> !cruzadas.contains(partida.identidadHash()))
                .toList();
        Set<Long> vales = new TreeSet<>(vouchers.normalizadosDeLiquidacionesPagadas(corrida.insumos()));
        vales.addAll(cruces.valesCruzadosPor(corridaId));
        List<VoucherACruzar> aCruzar = vouchers.aCruzarPorIds(List.copyOf(vales), llaves).stream()
                .filter(vale -> !vale.esRechazo())
                .map(vale -> new VoucherACruzar(vale.id(), vale.llaves(), vale.valor()))
                .toList();
        return new DatosDelCruce(niveles, aCruzar, universo, cruces.rechazadosDeLosArchivos(corrida.insumos()));
    }

    /** @param rechazadas por vale, las cuentas por cobrar con las que una persona rechazó cruzarlo (AP-264) */
    private record DatosDelCruce(
            List<NivelDeCruce> niveles,
            List<VoucherACruzar> aCruzar,
            List<PartidaCandidata> universo,
            Map<Long, Set<String>> rechazadas) {}

    private CamposCanonicos camposCanonicos() {
        return packs.comun()
                .flatMap(comun -> comun.pack().camposCanonicos())
                .orElseThrow(() -> new IllegalStateException("El pack común no está habilitado"));
    }

    /**
     * Cada bloque, en su transacción (TRX-04): los servicios dueños se unen a ella. El avance se anota después de
     * confirmarlo, para no contar lo que se deshace.
     */
    private <T> void enBloques(List<T> elementos, Consumer<List<T>> accion) {
        for (int desde = 0; desde < elementos.size(); desde += propiedades.bloque()) {
            List<T> bloque = elementos.subList(desde, Math.min(desde + propiedades.bloque(), elementos.size()));
            transaccion.executeWithoutResult(estado -> accion.accept(bloque));
            avance.sumar(bloque.size());
        }
    }

    /** Igual, para lo que se hace dentro de otro paso sin cambiar su avance. */
    private <T> void enBloquesSinAvance(List<T> elementos, Consumer<List<T>> accion) {
        for (int desde = 0; desde < elementos.size(); desde += propiedades.bloque()) {
            List<T> bloque = elementos.subList(desde, Math.min(desde + propiedades.bloque(), elementos.size()));
            transaccion.executeWithoutResult(estado -> accion.accept(bloque));
        }
    }
}
