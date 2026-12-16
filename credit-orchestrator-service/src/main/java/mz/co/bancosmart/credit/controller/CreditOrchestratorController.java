package mz.co.bancosmart.credit.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import mz.co.bancosmart.common.dto.AmlKycScreenRequest;
import mz.co.bancosmart.common.dto.AmlKycScreenResult;
import mz.co.bancosmart.common.dto.ApiResponse;
import mz.co.bancosmart.common.dto.CreateApprovalSessionRequest;
import mz.co.bancosmart.common.dto.DisbursedCallbackRequest;
import mz.co.bancosmart.common.dto.FaeDecisionCallbackRequest;
import mz.co.bancosmart.common.dto.ScvdFixationSubmitRequest;
import mz.co.bancosmart.common.enums.CreditApplicationStatus;
import mz.co.bancosmart.common.enums.DisbursementChannel;
import mz.co.bancosmart.common.security.RbacHelper;
import mz.co.bancosmart.credit.domain.AmlKycScreeningEntity;
import mz.co.bancosmart.credit.domain.CreditApplicationEntity;
import mz.co.bancosmart.credit.domain.RateParameterEntity;
import mz.co.bancosmart.credit.integration.BankEcosystemAdapter;
import mz.co.bancosmart.credit.integration.CreditIntegrationClient;
import mz.co.bancosmart.credit.repository.AmlKycScreeningRepository;
import mz.co.bancosmart.credit.repository.CreditApplicationRepository;
import mz.co.bancosmart.credit.repository.RateParameterRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "3. Simulador & Orquestrador de Crédito FAE", description = "Simulação com taxas parametrizadas do Banco Smart, submissão de fixação ao SCVD e histórico local")
public class CreditOrchestratorController {

    private final CreditApplicationRepository creditRepo;
    private final RateParameterRepository rateRepo;
    private final CreditIntegrationClient integrationClient;
    private final BankEcosystemAdapter bankAdapter;
    private final AmlKycScreeningRepository amlRepo;

    @Value("${bancosmart.security.enforce-rbac:false}")
    private boolean enforceRbac;

    @Value("${bancosmart.security.internal-key:BancoSmart-Internal-Service-Key-2026}")
    private String internalKey;

    public CreditOrchestratorController(CreditApplicationRepository creditRepo,
                                        RateParameterRepository rateRepo,
                                        CreditIntegrationClient integrationClient,
                                        BankEcosystemAdapter bankAdapter,
                                        AmlKycScreeningRepository amlRepo) {
        this.creditRepo = creditRepo;
        this.rateRepo = rateRepo;
        this.integrationClient = integrationClient;
        this.bankAdapter = bankAdapter;
        this.amlRepo = amlRepo;
    }

    public record SimulationRequest(
            @NotNull BigDecimal requestedAmountMzn,
            @Min(6) int termMonths,
            @NotNull BigDecimal availableMarginMzn,
            String operationType
    ) {}

    public record SimulationResponse(
            BigDecimal requestedAmountMzn,
            int termMonths,
            BigDecimal annualRatePercent,
            BigDecimal insuranceFeeMzn,
            BigDecimal stampDutyMzn,
            BigDecimal monthlyInstallmentMzn,
            BigDecimal totalCreditCostMzn,
            boolean eligibleWithinMargin,
            boolean requiresPhysicalGuarantee
    ) {}

    public record SubmitCreditRequest(
            @NotBlank String nuit,
            @NotNull BigDecimal requestedAmountMzn,
            @Min(6) int termMonths,
            @NotNull DisbursementChannel disbursementChannel,
            @NotBlank String destinationAccountOrPhone,
            String operationType,
            String agentCode
    ) {}

    public record UpdateRateRequest(
            @NotNull BigDecimal annualRatePercent,
            @NotNull BigDecimal insurancePercent,
            @NotNull BigDecimal stampDutyPercent,
            @NotNull BigDecimal physicalGuaranteeThreshold
    ) {}

    private RateParameterEntity getDefaultRates() {
        return rateRepo.findByProductCode("CONSIGNADO_FAE_DEFAULT")
                .orElseThrow(() -> new IllegalStateException("Parâmetros de taxas não encontrados."));
    }

    private BigDecimal computeInstallment(BigDecimal principal, BigDecimal annualRatePct, int months) {
        double r = annualRatePct.doubleValue() / 100.0 / 12.0;
        double inst = (principal.doubleValue() * r) / (1 - Math.pow(1 + r, -months));
        return BigDecimal.valueOf(inst).setScale(2, RoundingMode.HALF_UP);
    }

    @Operation(summary = "Simular Crédito Consignado FAE", description = "Calcula prestação mensal, seguro, imposto de selo, custo total e elegibilidade face à margem consignável.")
    @PostMapping("/simulations")
    public ResponseEntity<ApiResponse<SimulationResponse>> simulate(@Valid @RequestBody SimulationRequest req) {
        RateParameterEntity rates = getDefaultRates();
        BigDecimal installment = computeInstallment(req.requestedAmountMzn(), rates.getAnnualRatePercent(), req.termMonths());
        BigDecimal insurance = req.requestedAmountMzn().multiply(rates.getInsurancePercent())
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal stamp = req.requestedAmountMzn().multiply(rates.getStampDutyPercent())
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal totalCost = installment.multiply(BigDecimal.valueOf(req.termMonths()), MathContext.DECIMAL64)
                .add(insurance).add(stamp).setScale(2, RoundingMode.HALF_UP);

        boolean eligible = installment.compareTo(req.availableMarginMzn()) <= 0;
        boolean requiresGuarantee = req.requestedAmountMzn().compareTo(rates.getPhysicalGuaranteeThreshold()) > 0;

        SimulationResponse res = new SimulationResponse(
                req.requestedAmountMzn(), req.termMonths(), rates.getAnnualRatePercent(),
                insurance, stamp, installment, totalCost, eligible, requiresGuarantee
        );
        return ResponseEntity.ok(ApiResponse.ok("Simulação calculada com taxas parametrizadas do Banco Smart.", res));
    }

    @Operation(summary = "Actualizar Taxas e Limites (Backoffice)", description = "Actualiza juro anual, seguro, imposto de selo e limiar de garantia física (Requer ROLE_ADMIN).")
    @PutMapping("/simulations/rates")
    public ResponseEntity<ApiResponse<RateParameterEntity>> updateRates(
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @Valid @RequestBody UpdateRateRequest req) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas administradores podem actualizar taxas."));
        }
        RateParameterEntity rates = getDefaultRates();
        rates.setAnnualRatePercent(req.annualRatePercent());
        rates.setInsurancePercent(req.insurancePercent());
        rates.setStampDutyPercent(req.stampDutyPercent());
        rates.setPhysicalGuaranteeThreshold(req.physicalGuaranteeThreshold());
        rates.setUpdatedAt(Instant.now());
        return ResponseEntity.ok(ApiResponse.ok("Taxas e limites actualizados no Backoffice.", rateRepo.save(rates)));
    }

    @Operation(summary = "Listar Histórico de Pedidos de Crédito", description = "Consulta o histórico local dos pedidos submetidos pelo Banco Smart.")
    @GetMapping("/credits")
    public ResponseEntity<ApiResponse<List<CreditApplicationEntity>>> listCredits() {
        return ResponseEntity.ok(ApiResponse.ok("Pedidos de crédito consignado FAE.", creditRepo.findAll()));
    }

    @Operation(summary = "Submeter Pedido de Fixação (AML/KYC + SCVD + Link Web)", description = "Executa triagem AML/KYC obrigatória, submete fixação no SCVD, regista histórico local e cria sessão de aprovação web para o FAE.")
    @PostMapping("/credits")
    public ResponseEntity<ApiResponse<CreditApplicationEntity>> submitFixation(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ID, required = false) String actorId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @Valid @RequestBody SubmitCreditRequest req) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey,
                RbacHelper.ROLE_FAE, RbacHelper.ROLE_SUPPORT_AGENT, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Perfil sem permissão para submeter fixação."));
        }

        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            var existing = creditRepo.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) {
                return ResponseEntity.ok(ApiResponse.ok("Pedido idempotente recuperado.", existing.get()));
            }
        }

        // Triagem obrigatória AML/KYC no ecossistema do Banco Smart antes de avançar para fixação
        String generatedAppId = "BS-2026-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        AmlKycScreenResult amlResult = bankAdapter.screenAmlKyc(new AmlKycScreenRequest(
                req.nuit(), null, null, req.requestedAmountMzn(), generatedAppId
        ));
        AmlKycScreeningEntity amlEntity = new AmlKycScreeningEntity();
        amlEntity.setAmlReferenceId(amlResult.amlReferenceId());
        amlEntity.setApplicationId(generatedAppId);
        amlEntity.setNuit(amlResult.nuit());
        amlEntity.setStatus(amlResult.status());
        amlEntity.setRiskLevel(amlResult.riskLevel());
        amlEntity.setPepFlag(amlResult.pepFlag());
        amlEntity.setSanctionsMatch(amlResult.sanctionsMatch());
        amlEntity.setNotes(amlResult.notes());
        amlEntity.setScreenedAt(amlResult.screenedAt());
        amlRepo.save(amlEntity);

        if (!amlResult.isCleared()) {
            integrationClient.publishAudit("CREDIT_BLOCKED_AML_KYC",
                    actorId != null ? actorId : req.nuit(),
                    role != null ? role : RbacHelper.ROLE_FAE,
                    req.nuit(), generatedAppId,
                    "Submissão bloqueada pela triagem AML/KYC: " + amlResult.notes());
            return ResponseEntity.status(403)
                    .body(ApiResponse.error("Pedido bloqueado na triagem AML/KYC do Banco Smart: " + amlResult.notes()));
        }

        RateParameterEntity rates = getDefaultRates();
        BigDecimal installment = computeInstallment(req.requestedAmountMzn(), rates.getAnnualRatePercent(), req.termMonths());
        boolean requiresGuarantee = req.requestedAmountMzn().compareTo(rates.getPhysicalGuaranteeThreshold()) > 0;

        String scvdOrderRef = integrationClient.submitFixationToScvd(new ScvdFixationSubmitRequest(
                req.nuit(), req.requestedAmountMzn(), req.termMonths(),
                installment, "BANCO_SMART", req.agentCode()
        ));

        CreditApplicationEntity entity = new CreditApplicationEntity();
        entity.setApplicationId(generatedAppId);
        entity.setIdempotencyKey(idempotencyKey);
        entity.setNuit(req.nuit());
        entity.setOperationType(req.operationType() == null ? "NEW_LOAN" : req.operationType());
        entity.setRequestedAmountMzn(req.requestedAmountMzn());
        entity.setTermMonths(req.termMonths());
        entity.setMonthlyInstallmentMzn(installment);
        entity.setDisbursementChannel(req.disbursementChannel());
        entity.setDestinationReference(req.destinationAccountOrPhone());
        entity.setAgentCode(req.agentCode());
        entity.setMrfReference(scvdOrderRef);
        entity.setWebApprovalToken(UUID.randomUUID().toString());
        entity.setRequiresPhysicalGuarantee(requiresGuarantee);
        entity.setStatus(CreditApplicationStatus.AWAITING_FAE_WEB_APPROVAL);

        CreditApplicationEntity saved = creditRepo.save(entity);

        integrationClient.registerApprovalSession(new CreateApprovalSessionRequest(
                saved.getWebApprovalToken(),
                saved.getApplicationId(),
                saved.getNuit(),
                saved.getRequestedAmountMzn(),
                saved.getTermMonths(),
                saved.getMonthlyInstallmentMzn(),
                saved.getDisbursementChannel().name(),
                saved.getDestinationReference()
        ));

        integrationClient.publishAudit(
                "CREDIT_FIXATION_SUBMITTED",
                actorId != null ? actorId : (req.agentCode() != null ? req.agentCode() : req.nuit()),
                role != null ? role : (req.agentCode() != null ? RbacHelper.ROLE_SUPPORT_AGENT : RbacHelper.ROLE_FAE),
                saved.getNuit(),
                saved.getApplicationId(),
                "Fixação preventiva submetida: " + saved.getRequestedAmountMzn() + " MZN / " + saved.getTermMonths() + " meses"
        );

        return ResponseEntity.ok(ApiResponse.ok(
                "Triagem AML/KYC aprovada, fixação preventiva registada no MRF e Link Web gerado para o FAE.", saved));
    }

    @Operation(summary = "Confirmar Garantia Física / Livrança", description = "Marca conferência documental no Backoffice para montantes acima do limiar configurado (Requer ROLE_ADMIN).")
    @PatchMapping("/credits/{applicationId}/confirm-physical-guarantee")
    public ResponseEntity<ApiResponse<CreditApplicationEntity>> confirmGuarantee(
            @PathVariable String applicationId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas o Backoffice pode confirmar garantias físicas."));
        }
        return creditRepo.findByApplicationId(applicationId)
                .map(app -> {
                    app.setPhysicalGuaranteeConfirmed(true);
                    return ResponseEntity.ok(ApiResponse.ok("Livrança/garantia física conferida no Backoffice.", creditRepo.save(app)));
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /**
     * Callback interno chamado pelo web-approval-otp-service após o FAE confirmar Biometria + OTP.
     */
    @Operation(summary = "[Interno] Aplicar Decisão do FAE", description = "Callback interno chamado pelo web-approval-otp-service após confirmação via Biometria SCVD + OTP.")
    @PatchMapping("/credits/{applicationId}/fae-decision")
    public ResponseEntity<ApiResponse<CreditApplicationEntity>> applyFaeDecision(
            @PathVariable String applicationId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @RequestBody FaeDecisionCallbackRequest req) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey,
                RbacHelper.ROLE_INTERNAL, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Acesso interno restrito."));
        }
        return creditRepo.findByApplicationId(applicationId)
                .map(app -> {
                    CreditApplicationStatus next = "APPROVE".equalsIgnoreCase(req.decision())
                            ? CreditApplicationStatus.APPROVED_BY_FAE
                            : CreditApplicationStatus.REJECTED_BY_FAE;
                    app.setStatus(next);
                    CreditApplicationEntity saved = creditRepo.save(app);
                    integrationClient.publishAudit("CREDIT_FAE_DECISION", saved.getNuit(), RbacHelper.ROLE_FAE,
                            saved.getNuit(), saved.getApplicationId(), "Decisão do FAE aplicada: " + next);
                    return ResponseEntity.ok(ApiResponse.ok("Estado do pedido actualizado conforme decisão do FAE.", saved));
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /**
     * Callback interno chamado pelo disbursement-service após desembolso concluído.
     */
    @Operation(summary = "[Interno] Marcar Pedido como Desembolsado", description = "Callback interno chamado pelo disbursement-service após desembolso concluído.")
    @PatchMapping("/credits/{applicationId}/disbursed")
    public ResponseEntity<ApiResponse<CreditApplicationEntity>> markDisbursed(
            @PathVariable String applicationId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @RequestBody DisbursedCallbackRequest req) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey,
                RbacHelper.ROLE_INTERNAL, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Acesso interno restrito."));
        }
        return creditRepo.findByApplicationId(applicationId)
                .map(app -> {
                    app.setStatus(CreditApplicationStatus.DISBURSED);
                    CreditApplicationEntity saved = creditRepo.save(app);
                    integrationClient.publishAudit("CREDIT_DISBURSED", "disbursement-service", RbacHelper.ROLE_INTERNAL,
                            saved.getNuit(), saved.getApplicationId(), "Desembolso concluído: " + req.disbursementId());
                    return ResponseEntity.ok(ApiResponse.ok("Pedido marcado como desembolsado.", saved));
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
