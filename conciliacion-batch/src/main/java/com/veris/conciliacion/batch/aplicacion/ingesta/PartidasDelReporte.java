package com.veris.conciliacion.batch.aplicacion.ingesta;

import com.veris.conciliacion.batch.persistencia.ingesta.PartidaAbiertaErpRepository;
import com.veris.conciliacion.batch.persistencia.ingesta.PartidaAbiertaErpRepository.PartidaNueva;
import com.veris.conciliacion.core.canonical.IdentidadDePartida;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.expresiones.Valor;
import com.veris.conciliacion.core.parsing.ResultadoNormalizacion;
import com.veris.conciliacion.core.parsing.ResultadoNormalizacion.VoucherNormalizado;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Las partidas de un reporte de BC ya leído, listas para insertar, con su identidad de negocio (DEC-006 §3). Las
 * excluidas y las observadas no llegan aquí: se cuentan en los metadatos del archivo (AP-190).
 */
final class PartidasDelReporte {

    private PartidasDelReporte() {}

    static List<PartidaNueva> de(long archivoId, ResultadoNormalizacion resultado) {
        List<String> huellas =
                resultado.vouchers().stream().map(PartidasDelReporte::huella).toList();
        Set<String> repetidas = IdentidadDePartida.repetidas(huellas);
        List<PartidaNueva> partidas = new ArrayList<>();
        for (int i = 0; i < huellas.size(); i++) {
            VoucherNormalizado partida = resultado.vouchers().get(i);
            partidas.add(new PartidaNueva(
                    archivoId,
                    partida.linea(),
                    columnas(partida),
                    huellas.get(i),
                    IdentidadDePartida.REGLA,
                    !repetidas.contains(huellas.get(i)),
                    ColumnasNormalizadas.json(partida.raw()),
                    ColumnasNormalizadas.json(partida.valoresOriginales())));
        }
        return partidas;
    }

    /** La identidad, con los campos ya normalizados: las llaves sin ceros a la izquierda (AP-188). */
    private static String huella(VoucherNormalizado partida) {
        Money valor = partida.importe("valor_total")
                .orElseThrow(() -> new IllegalStateException(
                        "La partida de la línea " + partida.linea() + " no tiene importe: el layout lo exige"));
        return IdentidadDePartida.huella(
                partida.texto("lote").orElse(null),
                partida.texto("voucher").orElse(null),
                partida.texto("autorizacion").orElse(null),
                partida.texto("asiento").orElse(null),
                valor);
    }

    private static Map<String, Object> columnas(VoucherNormalizado partida) {
        Map<String, Object> columnas = new LinkedHashMap<>();
        PartidaAbiertaErpRepository.COLUMNAS.forEach((campo, columna) -> columnas.put(
                columna, ColumnasNormalizadas.comoColumna(partida.campos().getOrDefault(campo, Valor.Nulo.VALOR))));
        return columnas;
    }
}
