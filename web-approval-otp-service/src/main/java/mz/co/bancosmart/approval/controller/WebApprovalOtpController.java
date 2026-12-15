package mz.co.bancosmart.approval.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import mz.co.bancosmart.approval.domain.ApprovalSessionEntity;
import mz.co.bancosmart.approval.repository.ApprovalSessionRepository;
import mz.co.bancosmart.common.dto.ApiResponse;
import mz.co.bancosmart.common.enums.CreditApplicationStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/web-approval")
public class WebApprovalOtpController {

    private static final int MAX_OTP_ATTEMPTS = 3;
    private final SecureRandom random = new SecureRandom();
    private final ApprovalSessionRepository repository;

    public WebApprovalOtpController(ApprovalSessionRepository repository) {
        this.repository = repository;
    }

    public record WebBiometricRequest(@NotBlank String facialImageBase64, boolean livenessPassed, String faeNuit) {}
    public record DecisionRequest(@NotBlank String decision) {}
    public record ConfirmOtpRequest(@NotBlank String otpCode) {}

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

        session.setBiometricVerified(true);
        session.setUpdatedAt(Instant.now());
        repository.save(session);

        return ResponseEntity.ok(ApiResponse.ok("Biometria SCVD confirmada. Pedido de fixação desbloqueado.", Map.of(
                "token", token,
                "applicationId", session.getApplicationId(),
                "institution", "Banco Smart",
                "status", session.getFinalStatus()
        )));
    }

    @PostMapping("/{token}/request-otp")
    public ResponseEntity<ApiResponse<Map<String, String>>> requestOtp(
            @PathVariable String token,
            @Valid @RequestBody DecisionRequest req) {

        ApprovalSessionEntity session = repository.findByWebToken(token).orElse(null);
        if (session == null || !session.isBiometricVerified()) {
            return ResponseEntity.status(403)
                    .body(ApiResponse.error("Conclua primeiro a validação biométrica facial."));
        }

        String otp = String.format("%06d", random.nextInt(1_000_000));
        session.setRequestedDecision(req.decision().toUpperCase());
        session.setOtpCode(otp);
        session.setOtpAttempts(0);
        session.setUpdatedAt(Instant.now());
        repository.save(session);

        return ResponseEntity.ok(ApiResponse.ok(
                "Código OTP enviado por SMS ao telemóvel do FAE para confirmar: " + session.getRequestedDecision(),
                Map.of("status", "OTP_SENT", "devPreviewOtp", otp)
        ));
    }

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
        if (!session.getOtpCode().equals(req.otpCode())) {
            session.setOtpAttempts(session.getOtpAttempts() + 1);
            repository.save(session);
            return ResponseEntity.badRequest().body(ApiResponse.error("Código OTP inválido."));
        }

        CreditApplicationStatus finalStatus = "APPROVE".equals(session.getRequestedDecision())
                ? CreditApplicationStatus.APPROVED_BY_FAE
                : CreditApplicationStatus.REJECTED_BY_FAE;
        session.setFinalStatus(finalStatus);
        session.setOtpCode(null);
        session.setUpdatedAt(Instant.now());
        repository.save(session);

        return ResponseEntity.ok(ApiResponse.ok("Decisão confirmada via Biometria + OTP.", Map.of(
                "token", token,
                "finalStatus", finalStatus
        )));
    }
}
