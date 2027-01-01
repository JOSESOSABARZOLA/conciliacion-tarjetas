package com.veris.conciliacion.api.web.cruces;

import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.api.web.cruces.CrucePropuestoResponses.CandidataResponse;
import com.veris.conciliacion.api.web.cruces.CrucePropuestoResponses.CandidatasResponse;
import com.veris.conciliacion.api.web.cruces.CrucePropuestoResponses.ConfirmadoDelLoteResponse;
import com.veris.conciliacion.api.web.cruces.CrucePropuestoResponses.CrucePropuestoResponse;
import com.veris.conciliacion.api.web.cruces.CrucePropuestoResponses.CuentaPorCobrarResponse;
import com.veris.conciliacion.api.web.cruces.CrucePropuestoResponses.MatchConfirmadoResponse;
import com.veris.conciliacion.api.web.cruces.CrucePropuestoResponses.MatchLoteResponse;
import com.veris.conciliacion.api.web.cruces.CrucePropuestoResponses.MatchRechazadoResponse;
import com.veris.conciliacion.api.web.cruces.CrucePropuestoResponses.RechazadoDelLoteResponse;
import com.veris.conciliacion.api.web.cruces.CrucePropuestoResponses.ValeResponse;
import com.veris.conciliacion.api.web.errores.PaginaResponse;
import com.veris.conciliacion.api.web.errores.RastroDeErrorResponse.CuentaPorCobrarDelRastro;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.cruce.CrucePropuestoQueryService;
import com.veris.conciliacion.batch.aplicacion.cruce.CrucePropuestoQueryService.Candidata;
import com.veris.conciliacion.batch.aplicacion.cruce.CrucePropuestoQueryService.CrucePropuesto;
import com.veris.conciliacion.batch.aplicacion.cruce.CrucePropuestoQueryService.CuentaPorCobrarDelCruce;
import com.veris.conciliacion.batch.aplicacion.cruce.CrucePropuestoQueryService.OtraCuentaPorCobrar;
import com.veris.conciliacion.batch.aplicacion.cruce.CrucePropuestoQueryService.PaginaDeCruces;
import com.veris.conciliacion.batch.aplicacion.cruce.CrucePropuestoService;
import com.veris.conciliacion.batch.aplicacion.cruce.CrucePropuestoService.Confirmado;
import com.veris.conciliacion.batch.aplicacion.cruce.CrucePropuestoService.ResultadoDelLote;
import jakarta.validation.Valid;
import java.util.Optional;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Los cruces propuestos de un corte entre un vale y una cuenta por cobrar (SCR-009; HU-020): consultarlos, ver sus
 * candidatas, confirmarlos, rechazarlos y confirmarlos en bloque (OPA-030 a OPA-034; AP-264).
 */
@RestController
public class CrucePropuestoController {

    private static final int TAMANO_MAXIMO = 500;
    private static final String PROPUESTO = "PROPUESTO";

    private final CrucePropuestoQueryService consultas;
    private final CrucePropuestoService cruces;
    private final CorteQueryService cortes;

    public CrucePropuestoController(
            CrucePropuestoQueryService consultas, CrucePropuestoService cruces, CorteQueryService cortes) {
        this.consultas = consultas;
        this.cruces = cruces;
        this.cortes = cortes;
    }

    /** Los cruces en orden de id; el contrato admite {@code sort}, pero todavía no hay otro orden permitido. */
    @GetMapping("/api/v1/cortes/{id}/matches-debiles")
    public PaginaResponse<CrucePropuestoResponse> delCorte(
            @PathVariable("id") long corteId,
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "page", defaultValue = "0") int pagina,
            @RequestParam(name = "size", defaultValue = "50") int tamano,
            @RequestParam(name = "sort", required = false) String orden) {
        if (tamano > TAMANO_MAXIMO) {
            throw new ErrorDeLaApi(400, "PAGINA_DEMASIADO_GRANDE", "Una página tiene como máximo " + TAMANO_MAXIMO);
        }
        if (pagina < 0 || tamano < 1) {
            throw ErrorDeLaApi.campoNoValido(pagina < 0 ? "page" : "size", "debe ser positivo");
        }
        if (orden != null) {
            throw new ErrorDeLaApi(400, "ORDEN_NO_PERMITIDO", "Los cruces no admiten otro orden que el de llegada");
        }
        String pedido = estado == null ? PROPUESTO : estado;
        if (!CrucePropuestoQueryService.ESTADOS.contains(pedido)) {
            throw ErrorDeLaApi.campoNoValido("estado", "es PROPUESTO, CONFIRMADO, RECHAZADO u OBSERVADO");
        }
        if (cortes.porId(corteId).isEmpty()) {
            throw ErrorDeLaApi.noEncontrado("No existe el corte " + corteId);
        }
        PaginaDeCruces resultado = consultas.delCorte(corteId, pedido, pagina, tamano);
        return new PaginaResponse<>(
                resultado.contenido().stream()
                        .map(CrucePropuestoController::respuesta)
                        .toList(),
                resultado.pagina(),
                resultado.tamano(),
                resultado.totalElementos(),
                resultado.totalPaginas());
    }

    @GetMapping("/api/v1/matches/{id}/candidatas")
    public CandidatasResponse candidatas(@PathVariable("id") long matchId) {
        return new CandidatasResponse(consultas.candidatas(matchId).orElseThrow(() -> noExiste(matchId)).stream()
                .map(CrucePropuestoController::candidata)
                .toList());
    }

    @PostMapping("/api/v1/matches/{id}/confirmar")
    public MatchConfirmadoResponse confirmar(
            @PathVariable("id") long matchId,
            @RequestBody MatchConfirmarRequest peticion,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        existe(matchId);
        Confirmado confirmado =
                cruces.confirmar(matchId, Optional.ofNullable(peticion.partidaElegidaId()), usuario.id());
        return new MatchConfirmadoResponse(confirmado.estado(), usuario.nombre(), confirmado.confirmadoAt());
    }

    @PostMapping("/api/v1/matches/{id}/rechazar")
    public MatchRechazadoResponse rechazar(
            @PathVariable("id") long matchId,
            @Valid @RequestBody MatchRechazarRequest peticion,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        existe(matchId);
        return new MatchRechazadoResponse(
                cruces.rechazar(matchId, peticion.motivo().strip(), usuario.id()));
    }

    /** Cada cruce en su transacción: la respuesta dice cuál se confirmó y cuál no, fila por fila. */
    @PostMapping("/api/v1/matches/confirmar-lote")
    public MatchLoteResponse confirmarLote(
            @Valid @RequestBody MatchConfirmarLoteRequest peticion,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        ResultadoDelLote resultado = cruces.confirmarLote(peticion.matchIds(), usuario.id());
        return new MatchLoteResponse(
                resultado.confirmados().stream()
                        .map(confirmado -> new ConfirmadoDelLoteResponse(confirmado.matchId(), confirmado.estado()))
                        .toList(),
                resultado.noConfirmados().stream()
                        .map(no -> new RechazadoDelLoteResponse(no.matchId(), no.quePaso(), no.porQue()))
                        .toList());
    }

    private void existe(long matchId) {
        if (consultas.porId(matchId).isEmpty()) {
            throw noExiste(matchId);
        }
    }

    private static ErrorDeLaApi noExiste(long matchId) {
        return ErrorDeLaApi.noEncontrado("No existe el cruce " + matchId);
    }

    private static CrucePropuestoResponse respuesta(CrucePropuesto cruce) {
        return new CrucePropuestoResponse(
                cruce.matchId(),
                cruce.estado(),
                cruce.regla(),
                new ValeResponse(
                        cruce.vale().id(),
                        cruce.vale().liquidacion(),
                        cruce.vale().lote(),
                        cruce.vale().voucher(),
                        cruce.vale().autorizacion(),
                        cruce.vale().fecha(),
                        cruce.vale().valor().toString()),
                cuentaPorCobrar(cruce.cuentaPorCobrar()),
                cruce.noCoinciden(),
                cruce.candidatasAlternas(),
                cruce.porImporte(),
                cruce.otrasDelLoteYVoucher().stream()
                        .map(CrucePropuestoController::otra)
                        .toList(),
                cruce.observacion().orElse(null));
    }

    private static CuentaPorCobrarDelRastro otra(OtraCuentaPorCobrar otra) {
        CuentaPorCobrarDelCruce cuenta = otra.cuentaPorCobrar();
        return new CuentaPorCobrarDelRastro(
                cuenta.id(),
                cuenta.asiento(),
                cuenta.lote(),
                cuenta.voucher(),
                cuenta.autorizacion(),
                cuenta.fecha(),
                cuenta.valor().toString(),
                cuenta.perfil(),
                otra.noCoinciden(),
                otra.cruzadaConOtroVale());
    }

    private static CandidataResponse candidata(Candidata candidata) {
        return new CandidataResponse(
                cuentaPorCobrar(candidata.cuentaPorCobrar()), candidata.propuesta(), candidata.noCoinciden());
    }

    private static CuentaPorCobrarResponse cuentaPorCobrar(CuentaPorCobrarDelCruce cuenta) {
        return new CuentaPorCobrarResponse(
                cuenta.id(),
                cuenta.lote(),
                cuenta.voucher(),
                cuenta.autorizacion(),
                cuenta.fecha(),
                cuenta.valor().toString(),
                cuenta.asiento(),
                cuenta.perfil());
    }
}
