package com.veris.conciliacion.batch.aplicacion.errores;

import com.veris.conciliacion.batch.aplicacion.cruce.CruceQueryService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * VF-28: un vale solo se declara sobrante si no tiene cruce, ni propuesta débil pendiente, ni cuenta por cobrar
 * candidata en ningún banco (AP-225). Las candidatas son las que registró el último cruce del vale, en la corrida o en
 * el reproceso, contra las cuentas por cobrar de todos los bancos.
 */
@Component
public class VerificacionDeSobrante {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Las tres comprobaciones de VF-28 sobre un vale. */
    public record Verificacion(boolean sinCruce, boolean sinCuentaPorCobrar, boolean sinPropuestaDebil) {

        public boolean pasa() {
            return sinCruce && sinCuentaPorCobrar && sinPropuestaDebil;
        }

        /** Lo que falla, para decírselo a quien intenta derivar. */
        public String queFalla() {
            List<String> fallas = new ArrayList<>();
            if (!sinCruce) {
                fallas.add("el vale ya tiene un cruce");
            }
            if (!sinPropuestaDebil) {
                fallas.add("el vale tiene una propuesta de cruce débil pendiente");
            }
            if (!sinCuentaPorCobrar) {
                fallas.add("hay una cuenta por cobrar candidata para el vale");
            }
            return String.join("; ", fallas);
        }
    }

    private final CruceQueryService cruces;

    public VerificacionDeSobrante(CruceQueryService cruces) {
        this.cruces = cruces;
    }

    /**
     * @param candidatosPorVale las candidatas que registró el error de cada vale, en JSON, o nulo si no hubo
     * @return la verificación de cada vale
     */
    public Map<Long, Verificacion> verificar(Map<Long, String> candidatosPorVale) {
        Map<Long, String> cruceVivo = cruces.estadoDelCruceDeCadaVoucher(List.copyOf(candidatosPorVale.keySet()));
        Map<Long, Verificacion> verificaciones = new HashMap<>();
        candidatosPorVale.forEach((vale, candidatos) -> verificaciones.put(
                vale,
                new Verificacion(
                        !"CONFIRMADO".equals(cruceVivo.get(vale)),
                        sinCandidatas(candidatos),
                        !"PROPUESTO".equals(cruceVivo.get(vale)))));
        return verificaciones;
    }

    private static boolean sinCandidatas(String candidatos) {
        if (candidatos == null) {
            return true;
        }
        JsonNode lista = JSON.readTree(candidatos);
        return lista.isEmpty();
    }
}
