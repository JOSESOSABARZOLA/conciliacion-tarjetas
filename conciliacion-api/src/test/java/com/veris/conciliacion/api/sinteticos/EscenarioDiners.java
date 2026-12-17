package com.veris.conciliacion.api.sinteticos;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Una semana sintética de Diners: los vales de los tres Excel y las partidas de BC que les corresponden, con un caso
 * por vale. Con el mismo corte y la misma semilla sale siempre lo mismo.
 *
 * <p>Todo es inventado y está marcado como tal: los números, los perfiles, las cuentas, la comisión del 4,50 %, que
 * no es la de ningún contrato, y las retenciones del primer vale, que son importes fijos y no salen de ninguna tasa.
 * Solo el primer vale las lleva, para que el estado de cuenta pruebe que el banco deposita el valor a pagar menos las
 * retenciones (DIN-15; AP-260); no consumen números aleatorios, así que el resto del escenario no cambia. Pendiente de
 * validar con real.
 *
 * @param corte el martes que cierra la semana (DIN-01); el vale más reciente es de ese día
 */
record EscenarioDiners(LocalDate corte, List<ValeSintetico> vales, List<PartidaBcSintetica> partidas) {

    static final String PERFIL_DINERS = "TARJETAS DINERS SINTETICO";
    static final String PERFIL_OTRO_BANCO = "TARJETAS PACIFICARD SINTETICO";
    /** El perfil que se excluye del cruce por omisión (RB-12). */
    static final String PERFIL_EXCLUIDO = "clientes generales";

    static final String CUENTA_DINERS = "CXC-SINTETICA-DINERS";
    static final String CUENTA_OTRO_BANCO = "CXC-SINTETICA-PACIFICARD";
    /** Días del corte al pago: el jueves, cuando se acredita en el banco receptor (sintético). */
    private static final int DIAS_HASTA_EL_PAGO = 2;

    private static final BigDecimal COMISION_SINTETICA = new BigDecimal("0.0450");
    private static final BigDecimal UN_CENTAVO = new BigDecimal("0.01");
    private static final BigDecimal RETENCION_IVA_SINTETICA = new BigDecimal("0.30");
    private static final BigDecimal RETENCION_RENTA_SINTETICA = new BigDecimal("0.45");
    private static final int DIAS_DE_LA_SEMANA = 7;
    private static final int CUOTAS_DIFERIDO = 3;
    private static final String CEROS = "00";
    private static final String DIGITO_DE_MAS = "7";

    /** Los bloques de cada archivo: su marca y el caso de cada vale. */
    private record Bloque(GrupoDiners grupo, String marca, List<CasoSintetico> casos) {}

    private static final List<Bloque> BLOQUES = List.of(
            new Bloque(
                    GrupoDiners.DC,
                    "DINERS",
                    List.of(
                            CasoSintetico.EXACTO,
                            CasoSintetico.EXACTO,
                            CasoSintetico.EXACTO,
                            CasoSintetico.CEROS_A_LA_IZQUIERDA,
                            CasoSintetico.DIF_VALOR_CENTAVOS,
                            CasoSintetico.SIN_REGISTRO)),
            new Bloque(
                    GrupoDiners.DC,
                    "DISCOVER",
                    List.of(
                            CasoSintetico.EXACTO,
                            CasoSintetico.EXACTO,
                            CasoSintetico.RECHAZO_BANCO,
                            CasoSintetico.COLISION)),
            new Bloque(
                    GrupoDiners.ID,
                    "VISA",
                    List.of(CasoSintetico.EXACTO, CasoSintetico.EXACTO, CasoSintetico.EXACTO_DIFERIDO)),
            new Bloque(GrupoDiners.ID, "VISA", List.of(CasoSintetico.EXACTO, CasoSintetico.OTRO_BANCO)),
            new Bloque(
                    GrupoDiners.IDMC,
                    "MASTERCARD",
                    List.of(
                            CasoSintetico.EXACTO,
                            CasoSintetico.EXACTO,
                            CasoSintetico.EXACTO,
                            CasoSintetico.SIN_REGISTRO)));

    /** La fecha de pago de las liquidaciones del corte, la misma en su registro de cabecera y en el banco. */
    LocalDate fechaDePago() {
        return fechaDePago(corte);
    }

    static LocalDate fechaDePago(LocalDate corte) {
        return corte.plusDays(DIAS_HASTA_EL_PAGO);
    }

    static EscenarioDiners crear(LocalDate corte, long semilla) {
        if (corte.getDayOfWeek() != DayOfWeek.TUESDAY) {
            throw new IllegalArgumentException("El corte de Diners es un martes (DIN-01): " + corte);
        }
        Numeros numeros = new Numeros(new Random(semilla));
        List<ValeSintetico> vales = new ArrayList<>();
        int[] bloquesPorGrupo = new int[GrupoDiners.values().length];
        for (Bloque bloque : BLOQUES) {
            int numero = ++bloquesPorGrupo[bloque.grupo().ordinal()];
            String liquidacion = numeros.digitos(8);
            String lote = numeros.digitos(6);
            for (CasoSintetico caso : bloque.casos()) {
                boolean primero = vales.isEmpty();
                LocalDate fecha = primero ? corte : corte.minusDays(numeros.hasta(DIAS_DE_LA_SEMANA));
                vales.add(vale(bloque, numero, liquidacion, lote, caso, fecha, primero, numeros));
            }
        }
        return new EscenarioDiners(corte, List.copyOf(vales), partidas(vales, corte, numeros));
    }

    private static ValeSintetico vale(
            Bloque bloque,
            int numero,
            String liquidacion,
            String lote,
            CasoSintetico caso,
            LocalDate fecha,
            boolean conRetenciones,
            Numeros numeros) {
        BigDecimal total = numeros.importe();
        BigDecimal comision = total.multiply(COMISION_SINTETICA).setScale(2, RoundingMode.HALF_UP);
        String voucher = caso == CasoSintetico.CEROS_A_LA_IZQUIERDA ? numeros.digitos(4) : numeros.digitos(6);
        return new ValeSintetico(
                bloque.grupo(),
                bloque.marca(),
                numero,
                liquidacion,
                lote,
                voucher,
                numeros.digitos(6),
                fecha,
                total,
                comision,
                // El liquidador no paga nada de un vale que rechazó (AP-406)
                caso == CasoSintetico.RECHAZO_BANCO ? BigDecimal.ZERO : total.subtract(comision),
                conRetenciones ? RETENCION_IVA_SINTETICA : BigDecimal.ZERO,
                conRetenciones ? RETENCION_RENTA_SINTETICA : BigDecimal.ZERO,
                caso == CasoSintetico.EXACTO_DIFERIDO ? CUOTAS_DIFERIDO : 0,
                caso == CasoSintetico.RECHAZO_BANCO,
                caso);
    }

    /**
     * Las partidas del reporte después de que caja registró lo que faltaba: las mismas, más una igual a cada vale sin
     * registro (RF-043 p. 3), para probar el reproceso.
     */
    List<PartidaBcSintetica> partidasConElRegistroDeCaja() {
        List<PartidaBcSintetica> conRegistro = new ArrayList<>(partidas);
        vales.stream()
                .filter(vale -> vale.caso() == CasoSintetico.SIN_REGISTRO)
                .forEach(vale -> conRegistro.add(igual(vale, conRegistro.size())));
        return List.copyOf(conRegistro);
    }

    /**
     * Como {@link #partidasConElRegistroDeCaja()}, pero caja digitó otra autorización en lo que faltaba: esos vales ya
     * no cruzan por el primer nivel y solo los encuentra el segundo, por lote, voucher, valor y fecha (AP-261).
     */
    List<PartidaBcSintetica> partidasConElRegistroDeCajaYOtraAutorizacion() {
        List<PartidaBcSintetica> conRegistro = new ArrayList<>(partidas);
        vales.stream()
                .filter(vale -> vale.caso() == CasoSintetico.SIN_REGISTRO)
                .forEach(vale -> conRegistro.add(conOtraAutorizacion(igual(vale, conRegistro.size()))));
        return List.copyOf(conRegistro);
    }

    /**
     * Las partidas del reporte con dos novedades de caja sobre vales que cruzaban (AP-261): la del segundo vale exacto
     * trae otra autorización, y la del tercero está repetida tal cual, con su mismo asiento.
     */
    List<PartidaBcSintetica> partidasConNovedadesDeCaja() {
        List<ValeSintetico> exactos = vales.stream()
                .filter(vale -> vale.caso() == CasoSintetico.EXACTO)
                .toList();
        ValeSintetico malDigitado = exactos.get(1);
        ValeSintetico repetido = exactos.get(2);
        List<PartidaBcSintetica> conNovedades = new ArrayList<>();
        for (PartidaBcSintetica partida : partidas) {
            if (esLaDe(partida, malDigitado)) {
                conNovedades.add(conOtraAutorizacion(partida));
            } else {
                conNovedades.add(partida);
                if (esLaDe(partida, repetido)) {
                    conNovedades.add(partida);
                }
            }
        }
        return List.copyOf(conNovedades);
    }

    /**
     * Las novedades de caja y, además, otra cuenta por cobrar para el vale de la autorización mal digitada: con su lote,
     * su voucher y su valor, pero registrada el día anterior. El segundo nivel sigue proponiendo la del mismo día, y esta
     * queda como candidata alterna (CA-020-03).
     */
    List<PartidaBcSintetica> partidasConNovedadesDeCajaYOtraCandidata() {
        List<PartidaBcSintetica> conOtra = new ArrayList<>(partidasConNovedadesDeCaja());
        ValeSintetico malDigitado = vales.stream()
                .filter(vale -> vale.caso() == CasoSintetico.EXACTO)
                .toList()
                .get(1);
        conOtra.add(new PartidaBcSintetica(
                malDigitado.lote(),
                malDigitado.voucher(),
                malDigitado.autorizacion() + DIGITO_DE_MAS + DIGITO_DE_MAS,
                asiento(conOtra.size()),
                PERFIL_DINERS,
                malDigitado.total(),
                malDigitado.fechaVale().minusDays(1),
                CUENTA_DINERS,
                malDigitado.caso()));
        return List.copyOf(conOtra);
    }

    /**
     * Las partidas del reporte y, además, otra cuenta por cobrar para el primer vale exacto: con su lote, su voucher y su
     * autorización, pero con otro asiento y la mitad de su importe. El vale tiene dos candidatas y solo una con su
     * importe, como la colisión del DC real (AP-266; HC-01 del paso C).
     */
    List<PartidaBcSintetica> partidasConOtraDeOtroImporte() {
        List<PartidaBcSintetica> conOtra = new ArrayList<>(partidas);
        ValeSintetico primero = vales.stream()
                .filter(vale -> vale.caso() == CasoSintetico.EXACTO)
                .findFirst()
                .orElseThrow();
        conOtra.add(new PartidaBcSintetica(
                primero.lote(),
                primero.voucher(),
                primero.autorizacion(),
                asiento(conOtra.size()),
                PERFIL_DINERS,
                primero.total().divide(BigDecimal.TWO, 2, RoundingMode.DOWN),
                primero.fechaVale(),
                CUENTA_DINERS,
                primero.caso()));
        return List.copyOf(conOtra);
    }

    /** Las partidas del reporte con la del primer vale exacto registrada unos días después del vale (AP-402). */
    List<PartidaBcSintetica> partidasConOtraFecha(int dias) {
        ValeSintetico primero = vales.stream()
                .filter(vale -> vale.caso() == CasoSintetico.EXACTO)
                .findFirst()
                .orElseThrow();
        return partidas.stream()
                .map(partida -> esLaDe(partida, primero)
                        ? new PartidaBcSintetica(
                                partida.lote(),
                                partida.voucher(),
                                partida.autorizacion(),
                                partida.asiento(),
                                partida.perfil(),
                                partida.importe(),
                                primero.fechaVale().plusDays(dias),
                                partida.cuenta(),
                                partida.caso())
                        : partida)
                .toList();
    }

    /**
     * Las partidas del reporte con el primer vale exacto registrado en dos líneas (AP-364; EXC-03): las dos con su lote,
     * su voucher y su autorización, ninguna con su importe, y juntas lo suman al centavo.
     */
    List<PartidaBcSintetica> partidasConUnaEnVariasLineas() {
        ValeSintetico partido = vales.stream()
                .filter(vale -> vale.caso() == CasoSintetico.EXACTO)
                .findFirst()
                .orElseThrow();
        BigDecimal primera = partido.total().divide(BigDecimal.TWO, 2, RoundingMode.DOWN);
        List<PartidaBcSintetica> enDos = new ArrayList<>();
        for (PartidaBcSintetica partida : partidas) {
            if (esLaDe(partida, partido)) {
                enDos.add(new PartidaBcSintetica(
                        partida.lote(),
                        partida.voucher(),
                        partida.autorizacion(),
                        partida.asiento(),
                        partida.perfil(),
                        primera,
                        partida.fechaVencimiento(),
                        partida.cuenta(),
                        partida.caso()));
            } else {
                enDos.add(partida);
            }
        }
        enDos.add(new PartidaBcSintetica(
                partido.lote(),
                partido.voucher(),
                partido.autorizacion(),
                asiento(enDos.size()),
                PERFIL_DINERS,
                partido.total().subtract(primera),
                partido.fechaVale(),
                CUENTA_DINERS,
                partido.caso()));
        return List.copyOf(enDos);
    }

    /**
     * Las partidas del reporte y, además, una cuenta por cobrar parecida para el primer vale sin registro: con su lote y
     * su voucher, pero con otra autorización y un dólar más. No es candidata en ningún nivel: el vale sigue sin
     * registro, y el rastro la muestra como parecida (AP-276, D-T1).
     */
    List<PartidaBcSintetica> partidasConUnaParecida() {
        List<PartidaBcSintetica> conParecida = new ArrayList<>(partidas);
        ValeSintetico sinRegistro = vales.stream()
                .filter(vale -> vale.caso() == CasoSintetico.SIN_REGISTRO)
                .findFirst()
                .orElseThrow();
        conParecida.add(new PartidaBcSintetica(
                sinRegistro.lote(),
                sinRegistro.voucher(),
                sinRegistro.autorizacion() + DIGITO_DE_MAS,
                asiento(conParecida.size()),
                PERFIL_DINERS,
                sinRegistro.total().add(BigDecimal.ONE),
                sinRegistro.fechaVale(),
                CUENTA_DINERS,
                sinRegistro.caso()));
        return List.copyOf(conParecida);
    }

    private static boolean esLaDe(PartidaBcSintetica partida, ValeSintetico vale) {
        return partida.lote().equals(vale.lote())
                && partida.voucher().equals(vale.voucher())
                && partida.autorizacion().equals(vale.autorizacion());
    }

    /** La misma partida con un dígito de más en la autorización: ya no es la del vale. */
    private static PartidaBcSintetica conOtraAutorizacion(PartidaBcSintetica partida) {
        return new PartidaBcSintetica(
                partida.lote(),
                partida.voucher(),
                partida.autorizacion() + DIGITO_DE_MAS,
                partida.asiento(),
                partida.perfil(),
                partida.importe(),
                partida.fechaVencimiento(),
                partida.cuenta(),
                partida.caso());
    }

    private static List<PartidaBcSintetica> partidas(List<ValeSintetico> vales, LocalDate corte, Numeros numeros) {
        List<PartidaBcSintetica> partidas = new ArrayList<>();
        for (ValeSintetico vale : vales) {
            switch (vale.caso()) {
                case SIN_REGISTRO -> {
                    // sin partida
                }
                case CEROS_A_LA_IZQUIERDA ->
                    partidas.add(partida(
                            vale,
                            CEROS + vale.lote(),
                            CEROS + vale.voucher(),
                            vale.total(),
                            PERFIL_DINERS,
                            CUENTA_DINERS,
                            partidas.size()));
                case DIF_VALOR_CENTAVOS ->
                    partidas.add(partida(
                            vale,
                            vale.lote(),
                            vale.voucher(),
                            vale.total().add(UN_CENTAVO),
                            PERFIL_DINERS,
                            CUENTA_DINERS,
                            partidas.size()));
                case OTRO_BANCO ->
                    partidas.add(partida(
                            vale,
                            vale.lote(),
                            vale.voucher(),
                            vale.total(),
                            PERFIL_OTRO_BANCO,
                            CUENTA_OTRO_BANCO,
                            partidas.size()));
                case COLISION -> {
                    partidas.add(igual(vale, partidas.size()));
                    partidas.add(igual(vale, partidas.size()));
                }
                default -> partidas.add(igual(vale, partidas.size()));
            }
        }
        partidas.add(sinVale(CasoSintetico.PERFIL_EXCLUIDO, PERFIL_EXCLUIDO, corte, numeros, partidas.size()));
        partidas.add(sinVale(CasoSintetico.PARTIDA_SIN_VALE, PERFIL_DINERS, corte, numeros, partidas.size()));
        return List.copyOf(partidas);
    }

    private static PartidaBcSintetica igual(ValeSintetico vale, int orden) {
        return partida(vale, vale.lote(), vale.voucher(), vale.total(), PERFIL_DINERS, CUENTA_DINERS, orden);
    }

    private static PartidaBcSintetica partida(
            ValeSintetico vale,
            String lote,
            String voucher,
            BigDecimal importe,
            String perfil,
            String cuenta,
            int orden) {
        return new PartidaBcSintetica(
                lote,
                voucher,
                vale.autorizacion(),
                asiento(orden),
                perfil,
                importe,
                vale.fechaVale(),
                cuenta,
                vale.caso());
    }

    private static PartidaBcSintetica sinVale(
            CasoSintetico caso, String perfil, LocalDate corte, Numeros numeros, int orden) {
        return new PartidaBcSintetica(
                numeros.digitos(6),
                numeros.digitos(6),
                numeros.digitos(6),
                asiento(orden),
                perfil,
                numeros.importe(),
                corte.minusDays(DIAS_DE_LA_SEMANA),
                CUENTA_DINERS,
                caso);
    }

    private static String asiento(int orden) {
        return "AS-SINT-%05d".formatted(orden + 1);
    }

    /** Números al azar con la semilla dada, sin repetir llaves dentro del escenario. */
    private static final class Numeros {

        private static final int CENTAVOS_MINIMOS = 500;
        private static final int CENTAVOS_RANGO = 49_501;

        private final Random azar;
        private final Set<String> usados = new HashSet<>();

        Numeros(Random azar) {
            this.azar = azar;
        }

        /** Un número de {@code cuantos} dígitos que no empieza por cero y no se ha dado antes. */
        String digitos(int cuantos) {
            String numero;
            do {
                StringBuilder texto = new StringBuilder().append(1 + azar.nextInt(9));
                for (int i = 1; i < cuantos; i++) {
                    texto.append(azar.nextInt(10));
                }
                numero = texto.toString();
            } while (!usados.add(numero));
            return numero;
        }

        int hasta(int limite) {
            return azar.nextInt(limite);
        }

        /** Entre 5.00 y 500.00, con 2 decimales exactos. */
        BigDecimal importe() {
            return BigDecimal.valueOf(CENTAVOS_MINIMOS + azar.nextInt(CENTAVOS_RANGO), 2);
        }
    }
}
