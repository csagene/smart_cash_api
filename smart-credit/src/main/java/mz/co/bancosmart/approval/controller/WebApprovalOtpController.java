package mz.co.bancosmart.approval.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import mz.co.bancosmart.approval.domain.ApprovalSessionEntity;
import mz.co.bancosmart.approval.integration.WebApprovalIntegrationClient;
import mz.co.bancosmart.approval.repository.ApprovalSessionRepository;
import mz.co.bancosmart.common.dto.ApiResponse;
import mz.co.bancosmart.common.dto.CreateApprovalSessionRequest;
import mz.co.bancosmart.common.enums.CreditApplicationStatus;
import mz.co.bancosmart.common.security.RbacHelper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/web-approval")
@Tag(name = "5. Aprovação Expressa do FAE (Link Seguro Web + Biometria SCVD + OTP)", description = "Fluxo exclusivo do Funcionário Público: 1.º Biometria SCVD ao abrir link, visualização dos pedidos do SCVD, e 2.º OTP SMS")
public class WebApprovalOtpController {

    private static final int MAX_OTP_ATTEMPTS = 3;
    private final SecureRandom random = new SecureRandom();
    private final ApprovalSessionRepository repository;
    private final WebApprovalIntegrationClient integrationClient;

    @Value("${bancosmart.security.enforce-rbac:false}")
    private boolean enforceRbac;

    @Value("${bancosmart.security.internal-key:BancoSmart-Internal-Service-Key-2026}")
    private String internalKey;

    public WebApprovalOtpController(ApprovalSessionRepository repository,
                                    WebApprovalIntegrationClient integrationClient) {
        this.repository = repository;
        this.integrationClient = integrationClient;
    }

    public record WebBiometricRequest(@NotBlank String facialImageBase64, boolean livenessPassed, String faeNuit) {}

    public record DecisionRequest(
            @NotBlank String decision,
            String organico,
            String numeroTelefone,
            Boolean shareMyInfo
    ) {
        public DecisionRequest(String decision) {
            this(decision, null, null, null);
        }
    }

    public record ConfirmOtpRequest(
            String otpCode,
            String scadCreditCode
    ) {
        public ConfirmOtpRequest(String otpCode) {
            this(otpCode, null);
        }
    }

    /**
     * Endpoint interno chamado pelo credit-orchestrator-service ao criar um pedido de fixação.
     */
    @Operation(summary = "[Interno] Criar Sessão de Link Seguro", description = "Chamado pelo credit-orchestrator-service ao gerar o link web de aprovação para o FAE.")
    @PostMapping("/sessions")
    public ResponseEntity<ApiResponse<ApprovalSessionEntity>> createSession(
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @RequestBody CreateApprovalSessionRequest req) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey,
                RbacHelper.ROLE_INTERNAL, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Acesso interno restrito."));
        }

        ApprovalSessionEntity session = new ApprovalSessionEntity();
        session.setWebToken(req.webToken());
        session.setApplicationId(req.applicationId());
        session.setFaeNuit(req.faeNuit());
        session.setExpiresAt(Instant.now().plus(24, ChronoUnit.HOURS));
        ApprovalSessionEntity saved = repository.save(session);
        return ResponseEntity.ok(ApiResponse.ok("Sessão de aprovação web criada.", saved));
    }

    @Operation(summary = "Passo 1 do Link — Validar Biometria Facial no SCVD e Carregar Pedidos", description = "Exige validação facial via SCVD ao abrir o link seguro e retorna os pedidos de fixação directamente do SCVD.")
    @PostMapping("/{token}/verify-biometrics")
    public ResponseEntity<ApiResponse<Map<String, Object>>> verifyBiometricsOnLink(
            @PathVariable String token,
            @Valid @RequestBody WebBiometricRequest req) {

        if (!req.livenessPassed()) {
            return ResponseEntity.status(401)
                    .body(ApiResponse.error("Validação biométrica obrigatória falhou ao abrir o link."));
        }

        ApprovalSessionEntity session = repository.findByWebToken(token).orElseGet(() -> {
            ApprovalSessionEntity s = new ApprovalSessionEntity();
            s.setWebToken(token);
            s.setApplicationId("BS-2026-08412");
            s.setFaeNuit(req.faeNuit() == null ? "104892371" : req.faeNuit());
            s.setExpiresAt(Instant.now().plus(24, ChronoUnit.HOURS));
            return s;
        });

        if (Instant.now().isAfter(session.getExpiresAt())) {
            return ResponseEntity.status(410).body(ApiResponse.error("Link seguro expirado."));
        }

        boolean scvdValid = integrationClient.verifyBiometricsViaScvd(session.getFaeNuit(), req.facialImageBase64());
        if (!scvdValid) {
            return ResponseEntity.status(401)
                    .body(ApiResponse.error("Validação biométrica facial rejeitada pelo SCVD."));
        }

        session.setBiometricVerified(true);
        session.setUpdatedAt(Instant.now());
        repository.save(session);

        integrationClient.publishAudit("WEB_LINK_BIOMETRICS_VERIFIED", session.getFaeNuit(),
                session.getApplicationId(), "Biometria SCVD confirmada no link seguro do FAE.");

        var scvdOrders = integrationClient.fetchFixationOrdersFromScvd(session.getFaeNuit());

        return ResponseEntity.ok(ApiResponse.ok("Biometria SCVD confirmada. Pedidos de fixação carregados do SCVD.", Map.of(
                "token", token,
                "applicationId", session.getApplicationId(),
                "institution", "Banco Smart",
                "status", session.getFinalStatus(),
                "scvdFixationOrders", scvdOrders
        )));
    }

    @Operation(summary = "Passo 2 do Link — Solicitar Código OTP (Aprovar ou Rejeitar)", description = "Gera e envia código OTP de 6 dígitos por SMS ao telemóvel do FAE para confirmar APPROVE ou REJECT.")
    @PostMapping("/{token}/request-otp")
    public ResponseEntity<ApiResponse<Map<String, String>>> requestOtp(
            @PathVariable String token,
            @Valid @RequestBody DecisionRequest req) {

        ApprovalSessionEntity session = repository.findByWebToken(token).orElse(null);
        if (session == null || !session.isBiometricVerified()) {
            return ResponseEntity.status(403)
                    .body(ApiResponse.error("Conclua primeiro a validação biométrica facial."));
        }

        String codeToVerify;
        String deliveryChannel;
        if ("APPROVE".equalsIgnoreCase(req.decision())
                && req.organico() != null && !req.organico().isBlank()
                && req.numeroTelefone() != null && !req.numeroTelefone().isBlank()) {
            var scadGen = integrationClient.generateScadCreditCode(
                    session.getFaeNuit(),
                    req.organico(),
                    req.numeroTelefone(),
                    req.shareMyInfo() == null || req.shareMyInfo()
            );
            codeToVerify = scadGen != null && scadGen.token() != null
                    ? scadGen.token()
                    : String.format("%06d", random.nextInt(1_000_000));
            deliveryChannel = "SCAD_CREDIT_CODE_SENT";
        } else {
            codeToVerify = String.format("%06d", random.nextInt(1_000_000));
            deliveryChannel = "OTP_SENT";
        }

        session.setRequestedDecision(req.decision().toUpperCase());
        session.setOtpCode(codeToVerify);
        session.setOtpAttempts(0);
        session.setUpdatedAt(Instant.now());
        repository.save(session);

        return ResponseEntity.ok(ApiResponse.ok(
                "Código de confirmação enviado por SMS ao telemóvel do FAE para confirmar: " + session.getRequestedDecision(),
                Map.of("status", deliveryChannel, "devPreviewOtp", codeToVerify)
        ));
    }

    @Operation(summary = "Passo 3 do Link — Confirmar OTP e Enviar Decisão ao SCVD", description = "Valida o código OTP (máx. 3 tentativas), envia a decisão directamente ao SCVD e actualiza o histórico local.")
    @PostMapping("/{token}/confirm-otp")
    public ResponseEntity<ApiResponse<Map<String, Object>>> confirmOtp(
            @PathVariable String token,
            @Valid @RequestBody ConfirmOtpRequest req) {

        ApprovalSessionEntity session = repository.findByWebToken(token).orElse(null);
        if (session == null || session.getOtpCode() == null) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Nenhum OTP pendente para este link."));
        }
        if (session.getOtpAttempts() >= MAX_OTP_ATTEMPTS) {
            return ResponseEntity.status(429).body(ApiResponse.error("Limite máximo de tentativas OTP excedido."));
        }
        String providedCode = (req.scadCreditCode() != null && !req.scadCreditCode().isBlank())
                ? req.scadCreditCode().trim()
                : (req.otpCode() != null ? req.otpCode().trim() : "");

        if (providedCode.isEmpty()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Informe otpCode ou scadCreditCode."));
        }

        boolean isScadCode = (req.scadCreditCode() != null && !req.scadCreditCode().isBlank())
                || providedCode.toLowerCase().startsWith("cred");

        if (isScadCode) {
            var scadRes = integrationClient.validateScadCreditCode(providedCode);
            if (scadRes == null || !scadRes.valid()) {
                session.setOtpAttempts(session.getOtpAttempts() + 1);
                repository.save(session);
                return ResponseEntity.badRequest()
                        .body(ApiResponse.error("Código de Crédito SCAD inválido, expirado ou já consumido."));
            }
        } else if (!session.getOtpCode().equals(providedCode)) {
            session.setOtpAttempts(session.getOtpAttempts() + 1);
            repository.save(session);
            return ResponseEntity.badRequest().body(ApiResponse.error("Código OTP inválido."));
        }

        String decision = session.getRequestedDecision();
        CreditApplicationStatus finalStatus = "APPROVE".equals(decision)
                ? CreditApplicationStatus.APPROVED_BY_FAE
                : CreditApplicationStatus.REJECTED_BY_FAE;
        session.setFinalStatus(finalStatus);
        session.setOtpCode(null);
        session.setUpdatedAt(Instant.now());
        repository.save(session);

        integrationClient.sendDecisionToScvd(session.getApplicationId(), decision, session.getFaeNuit());
        integrationClient.notifyCreditOrchestrator(session.getApplicationId(), decision, token);
        integrationClient.publishAudit("WEB_LINK_OTP_CONFIRMED", session.getFaeNuit(),
                session.getApplicationId(), "Decisão FAE enviada ao SCVD via Biometria + OTP e gravada no histórico: " + finalStatus);

        return ResponseEntity.ok(ApiResponse.ok("Decisão confirmada via Biometria + OTP.", Map.of(
                "token", token,
                "finalStatus", finalStatus
        )));
    }
}
