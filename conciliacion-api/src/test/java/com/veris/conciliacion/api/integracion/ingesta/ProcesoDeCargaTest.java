package com.veris.conciliacion.api.integracion.ingesta;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.sinteticos.GeneradorDeSinteticos;
import com.veris.conciliacion.batch.aplicacion.ingesta.EntradaArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.EstadoArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.OrigenArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.ResultadoRecepcion;
import com.veris.conciliacion.batch.aplicacion.ingesta.TipoInsumo;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.parametros.PackDesplegado;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Varios ZIP en una sola corrida (AP-369; DEC-069; RB-48): las liquidaciones de un proceso de carga van a un solo corte,
 * que cubre de la primera a la última de sus semanas. Archivos sintéticos de Diners sobre PostgreSQL 18.7 real.
 */
@Tag("integracion")
@SpringBootTest(
        properties = {
            ConfiguracionDePrueba.ALMACEN,
            ConfiguracionDePrueba.PACKS_RUTA,
            ConfiguracionDePrueba.PACKS_COMMIT,
            ConfiguracionDePrueba.ENTRADA_TAMANO,
            ConfiguracionDePrueba.ENTRADA_FILAS,
            ConfiguracionDePrueba.ENTRADA_MIEMBROS,
            ConfiguracionDePrueba.ENTRADA_DESCOMPRIMIDO,
            ConfiguracionDePrueba.ENTRADA_RELACION,
            ConfiguracionDePrueba.CORRIDA_BLOQUE
        })
@DisplayName("Varios ZIP en una sola corrida (HU-015; AP-369)")
class ProcesoDeCargaTest {

    private static final String DINERS = "diners";

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
    }

    @Autowired
    private IngestaService ingesta;

    @Autowired
    private IngestaQueryService consultas;

    @Autowired
    private UsuarioQueryService usuarios;

    @Autowired
    private BankPackQueryService packs;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName(
            "CP-015-04-1 Dos ZIP de semanas no seguidas subidos juntos van a un solo corte, de la primera a la última"
                    + " semana, con los Excel de los dos como insumos de su corrida; la semana del medio, subida después sola,"
                    + " entra en ese corte (D1, D2)")
    void dosZipDeSemanasNoSeguidas() {
        LocalDate primera = ArchivosSinteticos.nuevoCorte();
        LocalDate delMedio = ArchivosSinteticos.nuevoCorte();
        LocalDate ultima = ArchivosSinteticos.nuevoCorte();
        UUID proceso = UUID.randomUUID();

        long zip1 = validado(zip(primera, Optional.of(proceso)));
        long zip2 = validado(zip(ultima, Optional.of(proceso)));

        long corte = corteDe(zip1);
        assertThat(corteDe(zip2)).as("los dos ZIP, un solo corte").isEqualTo(corte);
        assertThat(periodo(corte)).containsExactly(primera.minusDays(6), ultima);
        assertThat(consultas.insumosDelCorte(bancoId(), corte))
                .as("los Excel de los dos ZIP esperan la misma corrida")
                .containsAll(hijos(zip1))
                .containsAll(hijos(zip2));

        long suelto = validado(zip(delMedio, Optional.empty()));
        assertThat(corteDe(suelto))
                .as("una semana dentro del corte entra en él")
                .isEqualTo(corte);
        assertThat(contar(
                        "SELECT count(*) FROM cortes WHERE banco_id = ? AND fecha_desde = ?",
                        bancoId(),
                        delMedio.minusDays(6)))
                .as("sin un corte nuevo para la semana del medio")
                .isZero();
    }

    @Test
    @DisplayName("CP-015-04-2 Un corte abierto y sin corridas que queda dentro del periodo del proceso se absorbe: sus"
            + " liquidaciones pasan al corte del proceso y el suyo desaparece (D3)")
    void absorbeUnCorteSinCorridas() {
        LocalDate primera = ArchivosSinteticos.nuevoCorte();
        LocalDate delMedio = ArchivosSinteticos.nuevoCorte();
        LocalDate ultima = ArchivosSinteticos.nuevoCorte();
        long suelto = validado(zip(delMedio, Optional.empty()));
        long corteSuelto = corteDe(suelto);
        UUID proceso = UUID.randomUUID();

        long zip1 = validado(zip(primera, Optional.of(proceso)));
        long zip2 = validado(zip(ultima, Optional.of(proceso)));

        long corte = corteDe(zip1);
        assertThat(corteDe(zip2)).isEqualTo(corte);
        assertThat(corteDe(suelto))
                .as("la liquidación del corte absorbido pasa al del proceso")
                .isEqualTo(corte);
        assertThat(contar("SELECT count(*) FROM cortes WHERE id = ?", corteSuelto))
                .isZero();
        assertThat(periodo(corte)).containsExactly(primera.minusDays(6), ultima);
        assertThat(contar(
                        "SELECT count(*) FROM auditoria WHERE accion = 'ARCHIVO_VALIDADO'"
                                + " AND contexto ->> 'cortes_absorbidos' LIKE ?",
                        "%" + corteSuelto + "%"))
                .as("la absorción queda en la auditoría de la validación")
                .isOne();
    }

    @Test
    @DisplayName(
            "CP-015-04-3 Si el periodo del proceso pisa un corte que ya tiene corridas, el ZIP que lo pisaría se rechaza"
                    + " con su motivo y lo ya procesado no cambia (D3)")
    void noSeMezclaConUnCorteConCorridas() {
        LocalDate primera = ArchivosSinteticos.nuevoCorte();
        LocalDate conCorrida = ArchivosSinteticos.nuevoCorte();
        long suelto = validado(zip(conCorrida, Optional.empty()));
        long corteConCorrida = corteDe(suelto);
        corridaDe(corteConCorrida);
        UUID proceso = UUID.randomUUID();

        long zip1 = validado(zip(primera, Optional.of(proceso)));
        long zip2 = recibido(zip(conCorrida.plusWeeks(1), Optional.of(proceso)));

        assertThat(ingesta.validar(zip2)).isEqualTo(EstadoArchivo.RECHAZADO);
        assertThat(jdbc.queryForList(
                        "SELECT error_detalle FROM archivos_ingestados WHERE archivo_padre_id = ?", String.class, zip2))
                .anySatisfy(motivo -> assertThat(motivo).contains("ya tiene corridas"));
        assertThat(hijos(zip2)).as("ninguno de sus Excel queda validado").isEmpty();
        assertThat(corteDe(suelto)).as("lo ya procesado no cambia").isEqualTo(corteConCorrida);
        assertThat(periodo(corteDe(zip1))).containsExactly(primera.minusDays(6), primera);
    }

    @Test
    @DisplayName("CP-015-04-4 Un proceso que empieza en la semana de un corte que no está abierto se rechaza (D3)")
    void noSeMezclaConUnCorteNoAbierto() {
        LocalDate semana = ArchivosSinteticos.nuevoCorte();
        long suelto = validado(zip(semana, Optional.empty()));
        jdbc.update("UPDATE cortes SET estado = 'CONCILIADO_BANCO' WHERE id = ?", corteDe(suelto));

        long otro = recibido(zip(semana, Optional.of(UUID.randomUUID())));

        assertThat(ingesta.validar(otro)).isEqualTo(EstadoArchivo.RECHAZADO);
        assertThat(jdbc.queryForList(
                        "SELECT error_detalle FROM archivos_ingestados WHERE archivo_padre_id = ?", String.class, otro))
                .anySatisfy(motivo -> assertThat(motivo).contains("CONCILIADO_BANCO"));
        assertThat(hijos(otro)).isEmpty();
    }

    @Test
    @DisplayName("CP-015-04-5 Sin proceso, cada semana sigue teniendo su corte, como hasta ahora (AP-188)")
    void sinProcesoComoAntes() {
        LocalDate una = ArchivosSinteticos.nuevoCorte();
        LocalDate otra = ArchivosSinteticos.nuevoCorte();

        long zip1 = validado(zip(una, Optional.empty()));
        long zip2 = validado(zip(otra, Optional.empty()));

        assertThat(corteDe(zip1)).isNotEqualTo(corteDe(zip2));
        assertThat(periodo(corteDe(zip1))).containsExactly(una.minusDays(6), una);
        assertThat(periodo(corteDe(zip2))).containsExactly(otra.minusDays(6), otra);
    }

    private EntradaArchivo zip(LocalDate corte, Optional<UUID> proceso) {
        Map<String, byte[]> exceles = GeneradorDeSinteticos.excelesDeLaEntrega(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS), corte, ArchivosSinteticos.nuevaSemilla());
        return new EntradaArchivo(
                "entrega.zip",
                OrigenArchivo.CARGA_MANUAL,
                TipoInsumo.LIQUIDACION,
                DINERS,
                usuarios.idDelSistema(),
                new ByteArrayInputStream(ArchivosSinteticos.zip(exceles)),
                proceso);
    }

    private long recibido(EntradaArchivo entrada) {
        ResultadoRecepcion resultado = ingesta.recibir(entrada);
        assertThat(resultado).isInstanceOf(ResultadoRecepcion.Recibido.class);
        return ((ResultadoRecepcion.Recibido) resultado).archivoId();
    }

    private long validado(EntradaArchivo entrada) {
        long id = recibido(entrada);
        assertThat(ingesta.validar(id)).isEqualTo(EstadoArchivo.VALIDADO);
        return id;
    }

    /** El corte de los Excel validados de un ZIP: todos tienen el mismo. */
    private long corteDe(long zip) {
        List<Long> cortes = jdbc.queryForList(
                "SELECT DISTINCT CAST(metadatos ->> 'corte_id' AS bigint) FROM archivos_ingestados"
                        + " WHERE archivo_padre_id = ? AND estado = 'VALIDADO'",
                Long.class,
                zip);
        assertThat(cortes).hasSize(1);
        return cortes.getFirst();
    }

    private List<Long> hijos(long zip) {
        return jdbc.queryForList(
                "SELECT id FROM archivos_ingestados WHERE archivo_padre_id = ? AND estado = 'VALIDADO' ORDER BY id",
                Long.class,
                zip);
    }

    private List<LocalDate> periodo(long corte) {
        Map<String, Object> fila = jdbc.queryForMap("SELECT fecha_desde, fecha_hasta FROM cortes WHERE id = ?", corte);
        return List.of(
                ((java.sql.Date) fila.get("fecha_desde")).toLocalDate(),
                ((java.sql.Date) fila.get("fecha_hasta")).toLocalDate());
    }

    private long bancoId() {
        return jdbc.queryForObject("SELECT id FROM bancos WHERE codigo = ?", Long.class, DINERS);
    }

    private int contar(String sql, Object... argumentos) {
        return jdbc.queryForObject(sql, Integer.class, argumentos);
    }

    /** Una preparación del corte que falló: el corte ya tiene una corrida. */
    private void corridaDe(long corte) {
        PackDesplegado pack = packs.packDe(DINERS).orElseThrow();
        jdbc.update(
                "INSERT INTO corridas (banco_id, bank_pack_id, pack_version, git_commit, pack_hash, schema_version,"
                        + " corte_id, tipo, estado, created_by)"
                        + " SELECT banco_id, ?, ?, ?, ?, ?, id, 'PREPARACION', 'FALLIDA', ? FROM cortes WHERE id = ?",
                pack.bankPackId(),
                pack.pack().ref().packVersion(),
                pack.pack().ref().gitCommit(),
                pack.pack().ref().packHash(),
                pack.pack().ref().schemaVersion(),
                usuarios.idDelSistema(),
                corte);
    }
}
