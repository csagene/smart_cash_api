package mz.co.bancosmart.identity.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import mz.co.bancosmart.common.dto.ApiResponse;
import mz.co.bancosmart.common.security.SimpleJwtUtil;
import mz.co.bancosmart.identity.adapter.CedsifGatewayAdapter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;

@RestController
@RequestMapping("/api/v1/identity")
public class IdentityScvdController {

    private final CedsifGatewayAdapter cedsifAdapter;

    @Value("${bancosmart.scvd.min-score:96.0}")
    private double minScore;

    @Value("${bancosmart.security.jwt-secret:}")
    private String jwtSecret;

    public IdentityScvdController(CedsifGatewayAdapter cedsifAdapter) {
        this.cedsifAdapter = cedsifAdapter;
    }

    public record BiometricVerifyRequest(
            @NotBlank String nuit,
            @NotBlank String facialImageBase64,
            boolean livenessPassed,
            String agentCode
    ) {}

    public record FaeProfileResponse(
            String sessionJwt,
            String nuit,
            String fullName,
            String employerEntity,
            boolean activeEmployment,
            double biometricScore,
            BigDecimal netMonthlyIncomeMzn,
            BigDecimal availableConsignableMarginMzn
    ) {}

    @PostMapping("/verify-biometrics")
    public ResponseEntity<ApiResponse<FaeProfileResponse>> verifyBiometrics(
            @Valid @RequestBody BiometricVerifyRequest req) {

        if (!req.livenessPassed()) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error("Prova de vida (ISO 30107-3) falhou. Repita a captura ao vivo do FAE."));
        }

        CedsifGatewayAdapter.ScvdResult scvd = cedsifAdapter.verifyFace(
                req.nuit(), req.facialImageBase64(), req.livenessPassed());

        if (!scvd.matched() || scvd.score() < minScore) {
            return ResponseEntity.status(401)
                    .body(ApiResponse.error("Score biométrico SCVD abaixo do limiar mínimo (" + minScore + "%)."));
        }

        CedsifGatewayAdapter.EsistafeIncomeResult income = cedsifAdapter.fetchIncomeAndMargin(req.nuit());
        if (!income.activeEmployment()) {
            return ResponseEntity.status(403)
                    .body(ApiResponse.error("Vínculo funcional inactivo no e-SISTAFE."));
        }

        String jwt = SimpleJwtUtil.generateToken(req.nuit(), "ROLE_FAE", 1800, jwtSecret);
        FaeProfileResponse profile = new FaeProfileResponse(
                jwt, req.nuit(), scvd.fullName(), income.employerEntity(),
                income.activeEmployment(), scvd.score(),
                income.netMonthlyIncomeMzn(), income.availableConsignableMarginMzn()
        );
        return ResponseEntity.ok(ApiResponse.ok("Identidade SCVD validada e rendimento líquido carregado.", profile));
    }
}
