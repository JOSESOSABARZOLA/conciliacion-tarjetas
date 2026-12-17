package com.veris.conciliacion.api.sinteticos;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;

/**
 * El manifiesto de una entrega sintética: qué vale y qué partida representan cada caso y qué se espera de la corrida.
 * Es la guía de las pruebas funcionales; los resultados esperados son provisionales hasta la pieza 6.
 */
final class ManifiestoDeCasos {

    private ManifiestoDeCasos() {}

    static String escribir(EscenarioDiners escenario, long semilla) {
        StringBuilder texto = new StringBuilder();
        texto.append("# Casos de la entrega sintética de Diners del corte ")
                .append(escenario.corte())
                .append("\n\n")
                .append("**Datos sintéticos — pendiente-validar-con-real.** Generados con la semilla ")
                .append(semilla)
                .append(
                        " (TSK-040). Ningún dato es real; la comisión del 4,50 % es inventada. Los resultados esperados")
                .append(" son provisionales hasta la corrida (pieza 6), con el cruce exacto por lote, voucher y")
                .append(" autorización (AP-186).\n\n")
                .append("## Vales de Diners\n\n")
                .append("| Archivo | Bloque | Marca | Lote | Voucher | Autorización | Fecha del vale | Total |")
                .append(" Partidas en BC | Caso | Resultado esperado |\n")
                .append("|---|---|---|---|---|---|---|---|---|---|---|\n");
        for (ValeSintetico vale : escenario.vales()) {
            List<PartidaBcSintetica> suyas = escenario.partidas().stream()
                    .filter(p -> p.autorizacion().equals(vale.autorizacion()))
                    .toList();
            texto.append("| ")
                    .append(String.join(
                            " | ",
                            vale.grupo().archivo(),
                            Integer.toString(vale.bloque()),
                            vale.marca(),
                            vale.lote(),
                            vale.voucher(),
                            vale.autorizacion(),
                            vale.fechaVale().toString(),
                            vale.total().toPlainString(),
                            suyas.isEmpty() ? "—" : describir(suyas),
                            vale.caso().name(),
                            vale.caso().esperado()))
                    .append(" |\n");
        }
        texto.append("\n## Partidas de BC sin vale\n\n")
                .append("| Asiento | Perfil | Lote | Voucher | Importe | Caso | Resultado esperado |\n")
                .append("|---|---|---|---|---|---|---|\n");
        escenario.partidas().stream()
                .filter(p -> p.caso() == CasoSintetico.PERFIL_EXCLUIDO || p.caso() == CasoSintetico.PARTIDA_SIN_VALE)
                .forEach(p -> texto.append("| ")
                        .append(String.join(
                                " | ",
                                p.asiento(),
                                p.perfil(),
                                p.lote(),
                                p.voucher(),
                                p.importe().toPlainString(),
                                p.caso().name(),
                                p.caso().esperado()))
                        .append(" |\n"));
        texto.append("\n## Estado de cuenta del banco receptor\n\n")
                .append("`estado-cuenta/estado-cuenta-sintetico-<corte>.xlsx`, con el layout del pack común")
                .append(" (AP-226, Q-98). Se carga como estado de cuenta, eligiendo el banco receptor Banco Pichincha")
                .append(
                        " (cuenta sintética del perfil `local`), y se cruza desde el corte. Las acreditaciones llegan dos")
                .append(
                        " días después del corte. Trae además un crédito de Diners cuya liquidación no es del corte, que")
                .append(
                        " aparece aparte, y dos movimientos que no son de Diners (una comisión y una transferencia), que")
                .append(" se excluyen al cargarlo (PM-01). El valor depositado es el valor a pagar de los vales sin")
                .append(
                        " rechazados menos sus retenciones de IVA y de renta (DIN-15); solo el primer vale las trae.\n\n")
                .append("| Liquidación | Valor depositado | En el estado de cuenta | Resultado esperado al cruzar |\n")
                .append("|---|---|---|---|\n");
        EstadoCuentaSintetico.casos(escenario)
                .forEach(caso -> texto.append("| ")
                        .append(String.join(
                                " | ",
                                caso.liquidacion(),
                                caso.valorDepositado().toPlainString(),
                                caso.enElEstadoDeCuenta(),
                                caso.esperado()))
                        .append(" |\n"));
        texto.append("\n## Qué cubre cada caso\n\n| Caso | Qué es |\n|---|---|\n");
        for (CasoSintetico caso : CasoSintetico.values()) {
            texto.append("| ")
                    .append(caso.name())
                    .append(" | ")
                    .append(caso.descripcion())
                    .append(" |\n");
        }
        texto.append("\n## Estructura de los archivos\n\n")
                .append("- Cada Excel tiene una hoja, la cabecera en la fila 1 y bloques de cabecera (tipo 1), detalle")
                .append(" (tipo 2) y total (tipo 3). El total trae la suma del detalle en `EUT7VL`, `EUT8VL` y")
                .append(" `EUT9VL`: ")
                .append(totales(escenario))
                .append(".\n")
                .append("- El total de cada bloque no suma el vale rechazado por el liquidador, que no paga nada")
                .append(" (AP-409).\n")
                .append("- El de Visa repite la fila de cabecera entre sus dos bloques (DIN-10).\n")
                .append("- La variante descuadrada es otra semana, con el total del primer bloque de cada archivo")
                .append(" salvo el de Visa un centavo por encima: se rechaza con el cuadre por bloque.\n")
                .append("- El nombre del titular (`EUFKXT`) va vacío y la tarjeta usa el BIN 999999, que no es de")
                .append(" ningún emisor.\n");
        return texto.toString();
    }

    private static String describir(List<PartidaBcSintetica> partidas) {
        return partidas.stream()
                .map(p -> p.asiento() + " (" + p.lote() + "/" + p.voucher() + ", "
                        + p.importe().toPlainString() + ")")
                .collect(Collectors.joining("; "));
    }

    private static String totales(EscenarioDiners escenario) {
        BigDecimal total =
                escenario.vales().stream().map(ValeSintetico::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        return escenario.vales().size() + " vales por " + total.toPlainString() + " en total";
    }
}
