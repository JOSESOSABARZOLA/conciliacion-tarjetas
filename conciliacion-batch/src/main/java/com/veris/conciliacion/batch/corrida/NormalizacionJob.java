package com.veris.conciliacion.batch.corrida;

import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.ArchivoParaNormalizar;
import com.veris.conciliacion.batch.aplicacion.ingesta.LecturaDeLiquidacion;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.parametros.PackDesplegado;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherService;
import com.veris.conciliacion.core.parsing.ResultadoNormalizacion;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.batch.infrastructure.support.transaction.ResourcelessTransactionManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * El job mínimo de normalización para las pruebas del 04-dic (AP-189): un solo paso {@code NORMALIZAR}, que relee del
 * almacén cada Excel de liquidación validado del archivo y lo escribe a través de los dueños de cada tabla (DEC-057),
 * en una transacción por archivo. En la pieza 6 el paso entra en el job de la corrida y pasa a bloques (§7.1).
 */
@Configuration
public class NormalizacionJob {

    public static final String NOMBRE = "normalizacion";
    public static final String PASO = "NORMALIZAR";
    public static final String PARAMETRO_ARCHIVO = "archivoId";

    @Bean
    Job normalizacion(JobRepository repositorio, Step normalizar) {
        return new JobBuilder(NOMBRE, repositorio).start(normalizar).build();
    }

    @Bean
    Step normalizar(
            JobRepository repositorio,
            IngestaQueryService ingesta,
            LecturaDeLiquidacion lectura,
            VoucherService vouchers,
            CatalogoQueryService catalogos,
            BankPackQueryService packs) {
        return new StepBuilder(PASO, repositorio)
                .tasklet(
                        (contribucion, contexto) -> {
                            long archivoId = ((Number) contexto.getStepContext()
                                            .getJobParameters()
                                            .get(PARAMETRO_ARCHIVO))
                                    .longValue();
                            ExecutionContext resumen =
                                    contexto.getStepContext().getStepExecution().getExecutionContext();
                            int archivos = 0;
                            int registrados = 0;
                            for (ArchivoParaNormalizar archivo : ingesta.paraNormalizar(archivoId)) {
                                PackDesplegado pack = packSellado(archivo, catalogos, packs);
                                ResultadoNormalizacion resultado =
                                        lectura.leer(archivo.rutaAlmacen(), archivo.nombre(), pack);
                                registrados += vouchers.registrarNormalizacion(archivo, resultado)
                                        .vouchers();
                                archivos++;
                            }
                            resumen.putInt("archivos", archivos);
                            resumen.putInt("vouchers", registrados);
                            return RepeatStatus.FINISHED;
                        },
                        // Cada archivo va en la transacción de VoucherService: uno que falla no deshace los demás
                        new ResourcelessTransactionManager())
                .build();
    }

    /**
     * El pack con el que se validó el archivo. Si el despliegue cambió desde entonces, no se normaliza con otro: el
     * archivo se tiene que volver a validar.
     */
    private static PackDesplegado packSellado(
            ArchivoParaNormalizar archivo, CatalogoQueryService catalogos, BankPackQueryService packs) {
        PackDesplegado pack = catalogos
                .codigoDeBanco(archivo.bancoId())
                .flatMap(packs::packDe)
                .orElseThrow(() -> new IllegalStateException(
                        "El banco del archivo " + archivo.archivoId() + " ya no tiene un pack habilitado"));
        if (pack.bankPackId() != archivo.bankPackId()) {
            throw new IllegalStateException("El archivo " + archivo.archivoId() + " se validó con el pack "
                    + archivo.bankPackId() + " y el vigente es el " + pack.bankPackId());
        }
        return pack;
    }
}
