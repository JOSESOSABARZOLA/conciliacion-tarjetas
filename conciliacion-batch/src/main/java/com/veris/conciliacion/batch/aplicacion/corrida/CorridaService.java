package com.veris.conciliacion.batch.aplicacion.corrida;

import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaService;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.EtapasDelCorte;
import com.veris.conciliacion.batch.aplicacion.corrida.LanzamientoNoValido.Motivo;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService.CorteDeBanco;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionService;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionService.ErrorDeReproceso;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.CargaDelReporte;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.parametros.PackDesplegado;
import com.veris.conciliacion.batch.persistencia.corrida.CorridaRepository;
import com.veris.conciliacion.batch.persistencia.corrida.CorridaRepository.CorridaFila;
import com.veris.conciliacion.batch.persistencia.corrida.CorridaRepository.CorridaNueva;
import com.veris.conciliacion.core.control.Recuento;
import com.veris.conciliacion.core.control.ResultadoDeControl;
import com.veris.conciliacion.core.control.TerminoDeControl;
import com.veris.conciliacion.core.pack.BankPackRef;
import com.veris.conciliacion.core.puertos.Reloj;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** El dueño de {@code corridas} y {@code corrida_archivos} (CMP-ORQ; BACKEND_COMPONENT_DESIGN §3.2 y §7.2). */
@Service
public class CorridaService {

    /** También cuando se anuló el último: el anterior no vuelve (AP-321). */
    private static final String SIN_REPORTE = "No hay un reporte de BC vigente: cargue uno antes";

    private static final Logger LOG = LoggerFactory.getLogger(CorridaService.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String TABLA = "corridas";
    private static final String EN_EJECUCION = "EN_EJECUCION";
    private static final String CORTE_ABIERTO = "ABIERTO";
    /** La versión del esquema de {@code corridas.resultados} (DATA_MODEL_CHANGE_PROPOSAL §6, PMD-10 c). */
    private static final int VERSION_DE_RESULTADOS = 1;

    private final CorridaRepository corridas;
    private final CatalogoQueryService catalogos;
    private final BankPackQueryService packs;
    private final CorteQueryService cortes;
    private final IngestaQueryService ingestaConsultas;
    private final IngestaService ingesta;
    private final AuditoriaService auditoria;
    private final ErrorConciliacionService errores;
    private final CorridaQueryService consultas;
    private final Reloj reloj;
    private final ApplicationEventPublisher eventos;

    public CorridaService(
            CorridaRepository corridas,
            CatalogoQueryService catalogos,
            BankPackQueryService packs,
            CorteQueryService cortes,
            IngestaQueryService ingestaConsultas,
            IngestaService ingesta,
            AuditoriaService auditoria,
            ErrorConciliacionService errores,
            CorridaQueryService consultas,
            Reloj reloj,
            ApplicationEventPublisher eventos) {
        this.corridas = corridas;
        this.catalogos = catalogos;
        this.packs = packs;
        this.cortes = cortes;
        this.ingestaConsultas = ingestaConsultas;
        this.ingesta = ingesta;
        this.auditoria = auditoria;
        this.errores = errores;
        this.consultas = consultas;
        this.reloj = reloj;
        this.eventos = eventos;
    }

    /**
     * Una corrida lanzada.
     *
     * @param avisos lo que conviene saber antes de mirar su resultado, sin impedirla (CA-011-04)
     */
    public record Lanzamiento(long corridaId, List<String> avisos) {}

    /** La conciliación del corte (etapa 3). */
    @Transactional
    public Lanzamiento lanzar(String bancoCodigo, long corteId, long usuarioId) {
        return lanzar(bancoCodigo, corteId, Etapa.CONCILIAR, usuarioId);
    }

    /**
     * TRX-03: comprueba el corte y los insumos, sella el pack y, si concilia, la última carga del reporte de BC (DEC-006
     * p. 4), crea la corrida y, al confirmarse, lanza su job (§7.2). La preparación (etapa 1) no lleva el reporte del
     * ERP: normaliza, separa los rechazados y calcula (AP-293, D-P1).
     *
     * @throws LanzamientoNoValido si falta algo para la etapa, con el motivo
     * @throws CorridaEnCurso si ya hay una del mismo banco y corte (CA-019-04)
     */
    @Transactional
    public Lanzamiento lanzar(String bancoCodigo, long corteId, Etapa etapa, long usuarioId) {
        long bancoId = catalogos
                .idDeBanco(bancoCodigo)
                .orElseThrow(() -> new LanzamientoNoValido(
                        Motivo.BANCO_DESCONOCIDO, "El banco " + bancoCodigo + " no está en el catálogo"));
        PackDesplegado pack = packs.packDe(bancoCodigo)
                .orElseThrow(() -> new LanzamientoNoValido(
                        Motivo.SIN_PACK,
                        "El banco " + bancoCodigo + " no tiene un pack habilitado: revise el despliegue de packs"));
        CorteDeBanco corte = cortes.porId(corteId)
                .filter(encontrado -> encontrado.bancoId() == bancoId)
                .orElseThrow(() -> new LanzamientoNoValido(
                        Motivo.CORTE_DE_OTRO_BANCO, "El corte " + corteId + " no es de " + bancoCodigo));
        if (!CORTE_ABIERTO.equals(corte.estado())) {
            throw new LanzamientoNoValido(
                    Motivo.CORTE_NO_ABIERTO, "El corte " + corteId + " está " + corte.estado() + ": solo consulta");
        }
        // Antes que los insumos: los de una corrida en curso ya no están validados, y el motivo sería otro
        if (corridas.hayEnEjecucion(bancoId, corteId)) {
            throw new CorridaEnCurso(bancoCodigo, corteId);
        }
        TipoDeCorrida tipo = etapa == Etapa.PREPARAR ? TipoDeCorrida.PREPARACION : TipoDeCorrida.CONCILIACION;
        List<Long> revalidados;
        List<Long> insumos;
        if (tipo == TipoDeCorrida.PREPARACION) {
            // Antes de contar los insumos: volver a validar uno puede llevarlo a otro corte
            revalidados = revalidarInsumos(bancoCodigo, bancoId, corteId, pack, usuarioId);
            insumos = ingestaConsultas.insumosDelCorte(bancoId, corteId);
            if (insumos.isEmpty()) {
                throw new LanzamientoNoValido(
                        Motivo.SIN_INSUMOS, "El corte " + corteId + " no tiene liquidaciones validadas por preparar");
            }
        } else {
            revalidados = List.of();
            insumos = insumosDeLaConciliacion(corteId);
        }
        Optional<CargaDelReporte> carga = tipo == TipoDeCorrida.PREPARACION
                ? Optional.empty()
                : Optional.of(ingestaConsultas
                        .ultimaCargaDelReporte()
                        .orElseThrow(() -> new LanzamientoNoValido(Motivo.SIN_REPORTE_ERP, SIN_REPORTE)));
        BankPackRef ref = pack.pack().ref();
        long corridaId;
        try {
            corridaId = corridas.crear(
                    new CorridaNueva(
                            bancoId,
                            pack.bankPackId(),
                            ref.packVersion(),
                            ref.gitCommit(),
                            ref.packHash(),
                            ref.schemaVersion(),
                            carga.map(CargaDelReporte::archivoId).orElse(null),
                            corteId,
                            usuarioId),
                    tipo.name());
        } catch (DuplicateKeyException e) {
            throw new CorridaEnCurso(bancoCodigo, corteId);
        }
        corridas.anotarArchivos(corridaId, insumos);
        ingesta.anotarRevalidacion(
                corridaId, revalidados.stream().filter(insumos::contains).toList());
        Map<String, String> detalle = new LinkedHashMap<>();
        detalle.put("banco", bancoCodigo);
        detalle.put("corte_id", Long.toString(corteId));
        detalle.put("tipo", tipo.name());
        carga.ifPresent(cargada -> detalle.put("carga_reporte_id", Long.toString(cargada.archivoId())));
        detalle.put("insumos", Integer.toString(insumos.size()));
        auditoria.registrar(usuarioId, "CORRIDA_INICIADA", TABLA, corridaId, detalle);
        LOG.atInfo()
                .addKeyValue(ClavesDelRegistro.CORRIDA, Long.toString(corridaId))
                .log(
                        "Corrida {} iniciada (RLG-03): tipo {}, banco {}, corte {}, pack {} del commit {}, {} insumos",
                        corridaId,
                        tipo,
                        bancoCodigo,
                        corteId,
                        ref.packVersion(),
                        ref.gitCommit(),
                        insumos.size());
        List<String> avisos = new ArrayList<>();
        ingestaConsultas.revalidadosEn(corridaId, insumos).forEach(revalidado -> avisos.add(revalidado.aviso()));
        carga.ifPresent(cargada -> avisos.addAll(avisosDeLaCarga(cargada, corte)));
        avisos.forEach(aviso -> LOG.warn("Corrida {}: {}", corridaId, aviso));
        eventos.publishEvent(new CorridaLanzada(corridaId, tipo));
        return new Lanzamiento(corridaId, avisos);
    }

    /**
     * Los insumos de la conciliación (etapa 3): el corte preparado y el banco listo (AP-293, D-O1).
     *
     * @throws LanzamientoNoValido si hay archivos sin preparar, ninguna preparación completada o alguna liquidación espera
     *     una decisión frente al estado de cuenta
     */
    private List<Long> insumosDeLaConciliacion(long corteId) {
        EtapasDelCorte etapas = consultas.etapas(corteId);
        if (etapas.archivosSinPreparar() > 0) {
            throw new LanzamientoNoValido(
                    Motivo.CORTE_SIN_PREPARAR,
                    "El corte " + corteId + " tiene " + etapas.archivosSinPreparar()
                            + " archivos validados sin preparar: prepárelo antes de conciliarlo");
        }
        List<Long> preparados = consultas.archivosPreparados(corteId);
        if (!etapas.preparada() || preparados.isEmpty()) {
            throw new LanzamientoNoValido(
                    Motivo.CORTE_SIN_PREPARAR,
                    "El corte " + corteId + " no se ha preparado: prepárelo antes de conciliarlo");
        }
        if (!etapas.bancoListo()) {
            throw new LanzamientoNoValido(
                    Motivo.BANCO_PENDIENTE,
                    etapas.pendienteDelBanco().orElseThrow()
                            + ". Cruce las liquidaciones del corte " + corteId
                            + " y confirme o rechace cada una antes de conciliar con las cuentas por cobrar");
        }
        return preparados;
    }

    /**
     * La corrida se ejecuta con su pack (DOC-013 §3.1.6): un insumo que se validó con un pack que ya no está desplegado
     * se vuelve a validar con el habilitado antes de lanzarla (HC-08; AP-282). Si ya no pasa, o si sus vales ya se
     * normalizaron con el otro pack en una corrida que falló (D2 de AP-282), la corrida no se lanza.
     *
     * @return los insumos que se volvieron a validar
     */
    private List<Long> revalidarInsumos(
            String bancoCodigo, long bancoId, long corteId, PackDesplegado pack, long usuarioId) {
        String habilitado = pack.pack().ref().packVersion();
        List<Long> revalidados = new ArrayList<>();
        for (IngestaQueryService.InsumoConOtroPack insumo :
                ingestaConsultas.insumosConOtroPack(bancoId, corteId, pack.bankPackId())) {
            String anterior = packs.versionDe(insumo.bankPackId());
            String archivo = "El archivo «" + insumo.nombre() + "»";
            if (insumo.normalizado()) {
                throw new LanzamientoNoValido(
                        Motivo.INSUMO_CON_OTRO_PACK,
                        archivo + " ya se normalizó con el pack " + anterior + " de " + bancoCodigo
                                + " en una corrida que falló, y el habilitado es el " + habilitado
                                + ": sus vales no se vuelven a normalizar. Para conciliar este corte, vuelva a"
                                + " desplegar el pack " + anterior);
            }
            Optional<String> noPasa = ingesta.revalidar(insumo.archivoId(), pack, usuarioId);
            if (noPasa.isPresent()) {
                throw new LanzamientoNoValido(
                        Motivo.INSUMO_CON_OTRO_PACK,
                        archivo + " se validó con el pack " + anterior + " de " + bancoCodigo
                                + " y no pasa con el habilitado, el " + habilitado + ": " + noPasa.get()
                                + ". Anúlelo para conciliar el corte sin él");
            }
            revalidados.add(insumo.archivoId());
        }
        return revalidados;
    }

    /**
     * Un reproceso lanzado.
     *
     * @param alcance cuántos errores vuelve a cruzar
     */
    public record Reproceso(long corridaId, int alcance) {}

    /**
     * TRX-03 del reproceso (RF-044; FLN-07): una corrida {@code REPROCESO_ERRORES} enlazada a la última completada del
     * corte, con sus mismos insumos, el pack desplegado y la carga vigente del reporte (AP-223), que vuelve a cruzar
     * solo los errores abiertos; estos pasan a {@code EN_REPROCESO}. Al confirmarse, se lanza su job.
     *
     * @throws LanzamientoNoValido si el corte no está abierto, no se concilió nunca o no tiene errores que reprocesar
     * @throws CorridaEnCurso si ya hay una del mismo banco y corte
     */
    @Transactional
    public Reproceso reprocesar(long corteId, long usuarioId) {
        CorteDeBanco corte = cortes.porId(corteId)
                .orElseThrow(
                        () -> new LanzamientoNoValido(Motivo.CORTE_DE_OTRO_BANCO, "No existe el corte " + corteId));
        String bancoCodigo = catalogos
                .codigoDeBanco(corte.bancoId())
                .orElseThrow(() -> new LanzamientoNoValido(
                        Motivo.BANCO_DESCONOCIDO, "El banco " + corte.bancoId() + " no está en el catálogo"));
        if (!CORTE_ABIERTO.equals(corte.estado())) {
            throw new LanzamientoNoValido(
                    Motivo.CORTE_NO_ABIERTO, "El corte " + corteId + " está " + corte.estado() + ": solo consulta");
        }
        if (corridas.hayEnEjecucion(corte.bancoId(), corteId)) {
            throw new CorridaEnCurso(bancoCodigo, corteId);
        }
        long origen = corridas.ultimaCompletada(corteId)
                .orElseThrow(() -> new LanzamientoNoValido(
                        Motivo.SIN_CONCILIACION_PREVIA,
                        "El corte " + corteId + " aún no tiene una conciliación completada: concílielo primero"))
                .id();
        if (!consultas.etapas(corteId).conciliada()) {
            throw new LanzamientoNoValido(
                    Motivo.SIN_CONCILIACION_PREVIA,
                    "El corte " + corteId + " se volvió a preparar después de su última conciliación: concílielo"
                            + " antes de reprocesar sus errores");
        }
        List<ErrorDeReproceso> alcance = errores.reprocesables(corteId);
        if (alcance.isEmpty()) {
            throw new LanzamientoNoValido(
                    Motivo.SIN_ERRORES_ABIERTOS, "El corte " + corteId + " no tiene errores abiertos que reprocesar");
        }
        PackDesplegado pack = packs.packDe(bancoCodigo)
                .orElseThrow(() -> new LanzamientoNoValido(
                        Motivo.SIN_PACK,
                        "El banco " + bancoCodigo + " no tiene un pack habilitado: revise el despliegue de packs"));
        CargaDelReporte carga = ingestaConsultas
                .ultimaCargaDelReporte()
                .orElseThrow(() -> new LanzamientoNoValido(Motivo.SIN_REPORTE_ERP, SIN_REPORTE));
        BankPackRef ref = pack.pack().ref();
        long corridaId;
        try {
            corridaId = corridas.crearReproceso(
                    new CorridaNueva(
                            corte.bancoId(),
                            pack.bankPackId(),
                            ref.packVersion(),
                            ref.gitCommit(),
                            ref.packHash(),
                            ref.schemaVersion(),
                            carga.archivoId(),
                            corteId,
                            usuarioId),
                    origen);
        } catch (DuplicateKeyException e) {
            throw new CorridaEnCurso(bancoCodigo, corteId);
        }
        corridas.anotarArchivos(corridaId, corridas.archivos(origen));
        errores.pasarAReproceso(alcance, usuarioId, corridaId);
        auditoria.registrar(
                usuarioId,
                "CORRIDA_INICIADA",
                TABLA,
                corridaId,
                Map.of(
                        "banco", bancoCodigo,
                        "corte_id", Long.toString(corteId),
                        "tipo", "REPROCESO_ERRORES",
                        "corrida_origen_id", Long.toString(origen),
                        "carga_reporte_id", Long.toString(carga.archivoId()),
                        "alcance", Integer.toString(alcance.size())));
        LOG.atInfo()
                .addKeyValue(ClavesDelRegistro.CORRIDA, Long.toString(corridaId))
                .log(
                        "Corrida {} iniciada (RLG-03): tipo {}, banco {}, corte {}, pack {} del commit {}, corrida de"
                                + " origen {}, {} errores por reprocesar",
                        corridaId,
                        TipoDeCorrida.REPROCESO_ERRORES,
                        bancoCodigo,
                        corteId,
                        ref.packVersion(),
                        ref.gitCommit(),
                        origen,
                        alcance.size());
        eventos.publishEvent(new CorridaLanzada(corridaId, TipoDeCorrida.REPROCESO_ERRORES));
        return new Reproceso(corridaId, alcance.size());
    }

    /** Un reporte cargado antes del fin del corte puede no tener lo último que registró caja (CA-011-04). */
    public static List<String> avisosDeLaCarga(CargaDelReporte carga, CorteDeBanco corte) {
        List<String> avisos = new ArrayList<>();
        LocalDate cargada =
                carga.procesadaAt().atZoneSameInstant(Reloj.ZONA_NEGOCIO).toLocalDate();
        if (cargada.isBefore(corte.fechaHasta())) {
            avisos.add("El último reporte de BC se cargó el " + cargada + ", antes del fin del corte ("
                    + corte.fechaHasta() + "): puede faltar lo registrado después (CA-011-04)");
        }
        return avisos;
    }

    /**
     * Paso {@code PREPARAR}: anota el job de la corrida y pasa sus insumos a {@code PROCESANDO}. Se puede repetir.
     *
     * @throws IllegalStateException si la corrida ya no está en ejecución
     */
    @Transactional
    public void preparar(long corridaId, long jobInstanceId) {
        CorridaFila corrida = enEjecucion(corridaId);
        corridas.anotarJob(corrida.id(), jobInstanceId);
        ingesta.marcarProcesando(corridas.archivos(corridaId));
    }

    /**
     * Paso {@code PREPARAR} de la conciliación y del reproceso: solo anota el job. Sus insumos ya están
     * {@code PROCESADO} desde la preparación y así siguen: no se vuelven a leer (AP-293). Se puede repetir.
     */
    @Transactional
    public void anotarJob(long corridaId, long jobInstanceId) {
        corridas.anotarJob(enEjecucion(corridaId).id(), jobInstanceId);
    }

    /**
     * Paso {@code CONTROLAR}: guarda el resultado de la ecuación de control, la única fuente de la decisión de cierre y
     * de exportar (DEC-007), deja los insumos {@code PROCESADO} y la corrida {@code COMPLETADA}. Una corrida que no
     * cuadra también se completa, pero queda marcada y no se podrá exportar (CA-024-02).
     *
     * @param avisos lo que conviene saber del resultado
     */
    @Transactional
    public void completar(long corridaId, ResultadoDeControl resultado, List<String> avisos) {
        CorridaFila corrida = enEjecucion(corridaId);
        corridas.terminar(
                corridaId,
                "COMPLETADA",
                resultados(resultado, avisos).toString(),
                reloj.ahora().atOffset(ZoneOffset.UTC));
        ingesta.marcarProcesados(corridas.archivos(corridaId));
        auditoria.registrar(
                corrida.creadaPor(),
                "CORRIDA_FINALIZADA",
                TABLA,
                corridaId,
                Map.of("estado", "COMPLETADA", "cuadra", Boolean.toString(resultado.cuadra())));
        LOG.info(
                "Corrida {} terminada (RLG-03): COMPLETADA, cuadra {}; vales del banco {}, procesados {}, excluidos {}",
                corridaId,
                resultado.cuadra(),
                resultado.total().conteo(),
                resultado.procesado().conteo(),
                resultado.excluidas().conteo());
        if (!resultado.cuadra()) {
            LOG.error(
                    "ALERTA: la corrida {} no cuadra: difieren {} vales y {} (CA-024-02)",
                    corridaId,
                    resultado.diferencia().conteo(),
                    resultado.diferencia().monto());
        }
    }

    /**
     * La corrida termina {@code FALLIDA} y sus insumos, {@code ERROR_PROCESO}, para que otra corrida del corte los
     * retome (EST-01). Una que ya no está en ejecución no cambia.
     *
     * @param motivo qué pasó, sin datos de los archivos
     */
    @Transactional
    public void fallar(long corridaId, String motivo) {
        ObjectNode resultados =
                JSON.createObjectNode().put("version", VERSION_DE_RESULTADOS).put("motivo_fallo", motivo);
        boolean fallo = corridas.terminar(
                corridaId, "FALLIDA", resultados.toString(), reloj.ahora().atOffset(ZoneOffset.UTC));
        if (!fallo) {
            return;
        }
        ingesta.marcarErrorProceso(corridas.archivos(corridaId));
        CorridaFila corrida = corridas.porId(corridaId).orElseThrow();
        // Si era un reproceso, sus errores vuelven a la bandeja como estaban
        errores.liberarReproceso(corrida.corteId());
        auditoria.registrar(
                corrida.creadaPor(),
                "CORRIDA_FINALIZADA",
                TABLA,
                corridaId,
                Map.of("estado", "FALLIDA", "motivo", motivo));
        LOG.error("ALERTA: la corrida {} falló: {}", corridaId, motivo);
    }

    /**
     * Al arrancar, una corrida en ejecución no tiene job vivo: hay una sola instancia (DEC-024). Pasa a
     * {@code FALLIDA}, para que no bloquee su corte (§7.2 p. 4).
     *
     * @return cuántas había
     */
    @Transactional
    public int marcarInterrumpidas() {
        List<Long> interrumpidas = corridas.enEjecucion();
        interrumpidas.forEach(id -> fallar(id, "La aplicación se reinició durante la corrida: lance otra del corte"));
        return interrumpidas.size();
    }

    private CorridaFila enEjecucion(long corridaId) {
        CorridaFila corrida = corridas.porId(corridaId)
                .orElseThrow(() -> new IllegalStateException("No existe la corrida " + corridaId));
        if (!EN_EJECUCION.equals(corrida.estado())) {
            throw new IllegalStateException("La corrida " + corridaId + " está " + corrida.estado());
        }
        return corrida;
    }

    /** {@code corridas.resultados}, versión 1: cada término por separado, en conteo y en monto (PMD-10 c). */
    private static ObjectNode resultados(ResultadoDeControl resultado, List<String> avisos) {
        ObjectNode json = JSON.createObjectNode().put("version", VERSION_DE_RESULTADOS);
        ObjectNode conteos = json.putObject("conteos");
        ObjectNode montos = json.putObject("montos");
        for (TerminoDeControl termino : TerminoDeControl.values()) {
            poner(conteos, montos, termino.clave(), resultado.termino(termino));
        }
        poner(conteos, montos, "excluidas", resultado.excluidas());
        poner(conteos, montos, CorridaQueryService.ResultadosDeCorrida.TOTAL, resultado.total());
        json.put("cuadra_conteo", resultado.cuadraConteo());
        json.put("cuadra_monto", resultado.cuadraMonto());
        json.putObject("diferencia")
                .put("conteo", resultado.diferencia().conteo())
                .put("monto", resultado.diferencia().monto().toString());
        avisos.forEach(json.putArray("avisos")::add);
        return json;
    }

    private static void poner(ObjectNode conteos, ObjectNode montos, String clave, Recuento recuento) {
        conteos.put(clave, recuento.conteo());
        montos.put(clave, recuento.monto().toString());
    }
}
