package mz.co.bancosmart.identity.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import mz.co.bancosmart.common.dto.ApiResponse;
import mz.co.bancosmart.common.dto.ScvdFixationDecisionRequest;
import mz.co.bancosmart.common.dto.ScvdFixationOrderDto;
import mz.co.bancosmart.common.dto.ScvdFixationSubmitRequest;
import mz.co.bancosmart.common.security.SimpleJwtUtil;
import mz.co.bancosmart.identity.adapter.CedsifGatewayAdapter;
import mz.co.bancosmart.identity.messaging.IdentityAuditPublisher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.Base64;
import java.util.List;
import java.util.Map;

@RestController
@CrossOrigin(origins = "*")
@RequestMapping("/api/v1/identity")
@Tag(name = "1. Identidade & SCVD (CEDSIF, IP)", description = "Consulta de FAE, validação biométrica facial remota no SCVD e gestão de pedidos de fixação no SCVD")
public class IdentityScvdController {

    private final CedsifGatewayAdapter cedsifAdapter;
    private final IdentityAuditPublisher auditPublisher;

    @Value("${bancosmart.security.jwt-secret:}")
    private String jwtSecret;

    public IdentityScvdController(CedsifGatewayAdapter cedsifAdapter,
                                  IdentityAuditPublisher auditPublisher) {
        this.cedsifAdapter = cedsifAdapter;
        this.auditPublisher = auditPublisher;
    }

    public record BiometricBase64Request(
            @NotBlank String nuit,
            @NotBlank String facialImageBase64,
            String filename,
            String agentCode
    ) {}

    public record FaeLookupResponse(
            boolean isPublicEmployee,
            boolean activeEmployment,
            String nuit,
            String fullName,
            String employerEntity,
            BigDecimal netMonthlyIncomeMzn,
            BigDecimal availableConsignableMarginMzn,
            Map<String, Object> scvdDetails
    ) {}

    public record FaeProfileResponse(
            String sessionJwt,
            String nuit,
            String fullName,
            String employerEntity,
            boolean activeEmployment,
            boolean biometricValidatedByScvd,
            Double biometricScore,
            BigDecimal netMonthlyIncomeMzn,
            BigDecimal availableConsignableMarginMzn,
            Map<String, Object> scvdBiometricDetails
    ) {}

    /**
     * Passo 1 da Jornada: Introduzir NUIT e confirmar no SCVD
     * (findPublicEmployeeDetailsAssignmentByNuit/{nuit}) que é Funcionário Público (FAE).
     */
    @Operation(summary = "Passo 1 — Confirmar FAE pelo NUIT no SCVD", description = "Chama findPublicEmployeeDetailsAssignmentByNuit/{nuit} no SCVD para confirmar vínculo de Funcionário Público e carregar rendimento/margem.")
    @GetMapping("/fae/{nuit}")
    public ResponseEntity<ApiResponse<FaeLookupResponse>> lookupPublicEmployee(@PathVariable String nuit) {
        CedsifGatewayAdapter.PublicEmployeeResult employee = cedsifAdapter.findPublicEmployeeByNuit(nuit);
        if (!employee.isPublicEmployee()) {
            return ResponseEntity.status(404)
                    .body(ApiResponse.error("NUIT não encontrado como Funcionário Público (FAE) no SCVD."));
        }
        if (!employee.activeEmployment()) {
            return ResponseEntity.status(403)
                    .body(ApiResponse.error("Vínculo funcional inactivo no SCVD/e-SISTAFE."));
        }

        auditPublisher.publish("SCVD_FAE_LOOKUP", nuit, "ROLE_FAE", nuit,
                "Vínculo FAE confirmado no SCVD: " + employee.fullName());

        FaeLookupResponse res = new FaeLookupResponse(
                employee.isPublicEmployee(),
                employee.activeEmployment(),
                employee.nuit(),
                employee.fullName(),
                employee.employerEntity(),
                employee.netMonthlyIncomeMzn(),
                employee.availableConsignableMarginMzn(),
                employee.rawScvdData()
        );
        return ResponseEntity.ok(ApiResponse.ok("Funcionário Público confirmado via SCVD.", res));
    }

    /**
     * Passo 2 da Jornada (Multipart): Recebe a foto (File) + NUIT, delega 100% da validação facial
     * ao SCVD (/biometricws/biometric/validate-document), confirma vínculo FAE e emite JWT.
     */
    @Operation(summary = "Passo 2 — Validação Biométrica Facial no SCVD (Multipart)", description = "Envia foto (File) + NUIT diretamente para /biometricws/biometric/validate-document no SCVD e emite o JWT de sessão FAE.")
    @PostMapping(value = "/verify-biometrics", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<FaeProfileResponse>> verifyBiometricsMultipart(
            @RequestParam("nuit") String nuit,
            @RequestPart("File") MultipartFile file,
            @RequestParam(value = "agentCode", required = false) String agentCode) throws IOException {

        if (file == null || file.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error("Foto facial (File) obrigatória para validação no SCVD."));
        }
        return executeScvdBiometricFlow(nuit, file.getBytes(), file.getOriginalFilename(), agentCode);
    }

    /**
     * Passo 2 da Jornada (JSON Base64): Converte imagem Base64 para multipart/form-data
     * e envia directamente ao SCVD (/biometricws/biometric/validate-document).
     */
    @Operation(summary = "Passo 2 (Alternativa JSON) — Validação Biométrica Facial em Base64", description = "Converte imagem Base64 para multipart/form-data e envia ao SCVD para validação facial remota.")
    @PostMapping(value = "/verify-biometrics/base64", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<FaeProfileResponse>> verifyBiometricsBase64(
            @Valid @RequestBody BiometricBase64Request req) {

        byte[] imageBytes;
        try {
            String raw = req.facialImageBase64();
            int commaIdx = raw.indexOf(',');
            if (commaIdx > 0 && raw.substring(0, commaIdx).contains("base64")) {
                raw = raw.substring(commaIdx + 1);
            }
            imageBytes = Base64.getDecoder().decode(raw);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error("Imagem Base64 inválida."));
        }
        return executeScvdBiometricFlow(req.nuit(), imageBytes,
                req.filename() == null ? "selfie.jpg" : req.filename(), req.agentCode());
    }

    private ResponseEntity<ApiResponse<FaeProfileResponse>> executeScvdBiometricFlow(
            String nuit, byte[] imageBytes, String filename, String agentCode) {

        CedsifGatewayAdapter.PublicEmployeeResult employee = cedsifAdapter.findPublicEmployeeByNuit(nuit);
        if (!employee.isPublicEmployee()) {
            return ResponseEntity.status(404)
                    .body(ApiResponse.error("NUIT não confirmado como Funcionário Público no SCVD."));
        }
        if (!employee.activeEmployment()) {
            return ResponseEntity.status(403)
                    .body(ApiResponse.error("Vínculo funcional inactivo no SCVD/e-SISTAFE."));
        }

        CedsifGatewayAdapter.ScvdBiometricResult scvd = cedsifAdapter.validateBiometricsWithScvd(nuit, imageBytes, filename);
        if (!scvd.validatedByScvd()) {
            auditPublisher.publish("SCVD_BIOMETRIC_REJECTED", agentCode != null ? agentCode : nuit,
                    agentCode != null ? "ROLE_SUPPORT_AGENT" : "ROLE_FAE", nuit, scvd.message());
            return ResponseEntity.status(401)
                    .body(ApiResponse.error("Validação biométrica rejeitada pelo SCVD: " + scvd.message()));
        }

        String jwt = SimpleJwtUtil.generateToken(nuit, "ROLE_FAE", 1800, jwtSecret);
        auditPublisher.publish("SCVD_BIOMETRIC_VERIFIED", agentCode != null ? agentCode : nuit,
                agentCode != null ? "ROLE_SUPPORT_AGENT" : "ROLE_FAE", nuit,
                "Autenticação biométrica aprovada pelo SCVD.");

        FaeProfileResponse profile = new FaeProfileResponse(
                jwt,
                nuit,
                employee.fullName(),
                employee.employerEntity(),
                employee.activeEmployment(),
                true,
                scvd.score(),
                employee.netMonthlyIncomeMzn(),
                employee.availableConsignableMarginMzn(),
                scvd.rawScvdResponse()
        );
        return ResponseEntity.ok(ApiResponse.ok("Identidade biométrica validada pelo SCVD.", profile));
    }

    /**
     * Submete um pedido de fixação directamente no SCVD (fonte de verdade).
     */
    @Operation(summary = "Submeter Pedido de Fixação no SCVD", description = "Regista o pedido de fixação diretamente no SCVD (fonte de verdade; modo mock/real configurável).")
    @PostMapping("/scvd/fixations")
    public ResponseEntity<ApiResponse<ScvdFixationOrderDto>> submitFixationToScvd(
            @Valid @RequestBody ScvdFixationSubmitRequest req) {
        ScvdFixationOrderDto order = cedsifAdapter.submitFixationOrder(req);
        auditPublisher.publish("SCVD_FIXATION_SUBMITTED",
                req.agentCode() != null ? req.agentCode() : req.nuit(),
                req.agentCode() != null ? "ROLE_SUPPORT_AGENT" : "ROLE_FAE",
                req.nuit(), "Pedido de fixação submetido no SCVD: " + order.scvdOrderId());
        return ResponseEntity.ok(ApiResponse.ok("Pedido de fixação submetido no SCVD.", order));
    }

    /**
     * Lista os pedidos de fixação directamente da fonte de verdade (SCVD) para apresentação ao FAE.
     */
    @Operation(summary = "Listar Pedidos de Fixação Submetidos no SCVD", description = "Obtém os pedidos de fixação de um FAE diretamente da fonte de verdade (SCVD).")
    @GetMapping("/scvd/fixations/{nuit}")
    public ResponseEntity<ApiResponse<List<ScvdFixationOrderDto>>> listFixationsFromScvd(@PathVariable String nuit) {
        List<ScvdFixationOrderDto> orders = cedsifAdapter.listFixationOrdersByNuit(nuit);
        return ResponseEntity.ok(ApiResponse.ok("Pedidos de fixação obtidos do SCVD.", orders));
    }

    /**
     * Envia a decisão (APPROVE / REJECT) directamente ao SCVD após validação Biométrica + OTP.
     */
    @Operation(summary = "Aprovar ou Rejeitar Pedido de Fixação no SCVD", description = "Encaminha a decisão do FAE (APPROVE / REJECT) diretamente ao SCVD após Biometria + OTP.")
    @PostMapping("/scvd/fixations/{scvdOrderId}/decision")
    public ResponseEntity<ApiResponse<ScvdFixationOrderDto>> decideFixationInScvd(
            @PathVariable String scvdOrderId,
            @Valid @RequestBody ScvdFixationDecisionRequest req) {
        ScvdFixationOrderDto updated = cedsifAdapter.decideFixationOrder(scvdOrderId, req);
        auditPublisher.publish("SCVD_FIXATION_DECIDED", req.nuit(), "ROLE_FAE", req.nuit(),
                "Decisão enviada ao SCVD para " + scvdOrderId + ": " + updated.status());
        return ResponseEntity.ok(ApiResponse.ok("Decisão processada pelo SCVD.", updated));
    }
}
