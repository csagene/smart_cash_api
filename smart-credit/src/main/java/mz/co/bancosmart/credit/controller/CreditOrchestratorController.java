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
import mz.co.bancosmart.credit.domain.CreditProductEntity;
import mz.co.bancosmart.credit.domain.RateParameterEntity;
import mz.co.bancosmart.credit.integration.BankEcosystemAdapter;
import mz.co.bancosmart.credit.integration.CreditIntegrationClient;
import mz.co.bancosmart.credit.repository.AmlKycScreeningRepository;
import mz.co.bancosmart.credit.repository.CreditApplicationRepository;
import mz.co.bancosmart.credit.repository.CreditProductRepository;
import mz.co.bancosmart.credit.repository.RateParameterRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@CrossOrigin(origins = "*")
@Tag(name = "3. Simulador & Orquestrador de Crédito FAE", description = "Simulação com produtos/taxas parametrizadas do Banco Smart, submissão de fixação e histórico local")
public class CreditOrchestratorController {

    private final CreditApplicationRepository creditRepo;
    private final RateParameterRepository rateRepo;
    private final CreditProductRepository productRepo;
    private final CreditIntegrationClient integrationClient;
    private final BankEcosystemAdapter bankAdapter;
    private final AmlKycScreeningRepository amlRepo;

    @Value("${bancosmart.security.enforce-rbac:false}")
    private boolean enforceRbac;

    @Value("${bancosmart.security.internal-key:BancoSmart-Internal-Service-Key-2026}")
    private String internalKey;

    public CreditOrchestratorController(CreditApplicationRepository creditRepo,
                                        RateParameterRepository rateRepo,
                                        CreditProductRepository productRepo,
                                        CreditIntegrationClient integrationClient,
                                        BankEcosystemAdapter bankAdapter,
                                        AmlKycScreeningRepository amlRepo) {
        this.creditRepo = creditRepo;
        this.rateRepo = rateRepo;
        this.productRepo = productRepo;
        this.integrationClient = integrationClient;
        this.bankAdapter = bankAdapter;
        this.amlRepo = amlRepo;
    }

    public record SimulationRequest(
            @NotNull BigDecimal requestedAmountMzn,
            @Min(1) int termMonths,
            @NotNull BigDecimal availableMarginMzn,
            String operationType,
            String productCode,
            Long creditTypeId,
            BigDecimal monthlySalaryMzn
    ) {
        public SimulationRequest(BigDecimal requestedAmountMzn, int termMonths, BigDecimal availableMarginMzn, String operationType) {
            this(requestedAmountMzn, termMonths, availableMarginMzn, operationType, null, null, null);
        }
    }

    public record SimulationResponse(
            BigDecimal requestedAmountMzn,
            int termMonths,
            BigDecimal annualRatePercent,
            BigDecimal insuranceFeeMzn,
            BigDecimal stampDutyMzn,
            BigDecimal processingFeeMzn,
            BigDecimal monthlyInstallmentMzn,
            BigDecimal totalCreditCostMzn,
            BigDecimal effortRatePercent,
            BigDecimal maximumEffortRatePercent,
            boolean eligibleWithinMargin,
            boolean withinProductLimits,
            boolean requiresPhysicalGuarantee,
            String bankName,
            String productCode,
            String productDescription,
            String creditTypeCode,
            String creditTypeDescription,
            String validationMessage
    ) {}

    public record SubmitCreditRequest(
            @NotBlank String nuit,
            @NotNull BigDecimal requestedAmountMzn,
            @Min(1) int termMonths,
            @NotNull DisbursementChannel disbursementChannel,
            @NotBlank String destinationAccountOrPhone,
            String operationType,
            String agentCode,
            String productCode
    ) {
        public SubmitCreditRequest(String nuit, BigDecimal requestedAmountMzn, int termMonths,
                                   DisbursementChannel disbursementChannel, String destinationAccountOrPhone,
                                   String operationType, String agentCode) {
            this(nuit, requestedAmountMzn, termMonths, disbursementChannel, destinationAccountOrPhone,
                    operationType, agentCode, null);
        }
    }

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

    private CreditProductEntity resolveProduct(String productCode, Long creditTypeId) {
        if (productCode != null && !productCode.isBlank()) {
            return productRepo.findByCodeIgnoreCase(productCode.trim())
                    .filter(CreditProductEntity::isActive)
                    .orElseThrow(() -> new IllegalArgumentException("Produto de crédito não encontrado ou inactivo: " + productCode));
        }
        if (creditTypeId != null) {
            List<CreditProductEntity> byType = productRepo.findByCreditType_IdAndActiveTrueOrderByInterestRateAsc(creditTypeId);
            if (!byType.isEmpty()) {
                return byType.get(0);
            }
        }
        return productRepo.findByCodeIgnoreCase("SMART_CONSUMO_FAE")
                .filter(CreditProductEntity::isActive)
                .orElseGet(() -> productRepo.findByActiveTrueOrderByIdAsc().stream().findFirst().orElse(null));
    }

    private BigDecimal computeInstallment(BigDecimal principal, BigDecimal annualRatePct, int months) {
        double r = annualRatePct.doubleValue() / 100.0 / 12.0;
        if (r <= 0.0) {
            return principal.divide(BigDecimal.valueOf(months), 2, RoundingMode.HALF_UP);
        }
        double inst = (principal.doubleValue() * r) / (1 - Math.pow(1 + r, -months));
        return BigDecimal.valueOf(inst).setScale(2, RoundingMode.HALF_UP);
    }

    private SimulationResponse buildProductSimulation(CreditProductEntity product,
                                                      BigDecimal requestedAmount,
                                                      int termMonths,
                                                      BigDecimal availableMargin,
                                                      BigDecimal monthlySalary) {
        BigDecimal installment = computeInstallment(requestedAmount, product.getInterestRate(), termMonths);
        BigDecimal insurance = requestedAmount.multiply(product.getInsurancePercent())
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal stamp = requestedAmount.multiply(product.getStampDutyPercent())
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal processingFee = requestedAmount.multiply(product.getProcessingFeePercent())
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal totalCost = installment.multiply(BigDecimal.valueOf(termMonths), MathContext.DECIMAL64)
                .add(insurance).add(stamp).add(processingFee).setScale(2, RoundingMode.HALF_UP);

        BigDecimal maxEffortRate = product.getCreditType().getMaximumEffortRate();
        BigDecimal effortRate = BigDecimal.ZERO;
        boolean withinEffortRate = true;
        if (monthlySalary != null && monthlySalary.compareTo(BigDecimal.ZERO) > 0) {
            effortRate = installment.multiply(BigDecimal.valueOf(100))
                    .divide(monthlySalary, 2, RoundingMode.HALF_UP);
            withinEffortRate = effortRate.compareTo(maxEffortRate) <= 0;
        }

        boolean withinAmount = requestedAmount.compareTo(product.getMinimumPrincipal()) >= 0
                && requestedAmount.compareTo(product.getMaximumPrincipal()) <= 0;
        boolean withinPeriod = termMonths >= product.getMinimumPaymentPeriod()
                && termMonths <= product.getMaximumPaymentPeriod();
        boolean withinLimits = withinAmount && withinPeriod;

        boolean withinMargin = availableMargin == null
                || availableMargin.compareTo(BigDecimal.ZERO) <= 0
                || installment.compareTo(availableMargin) <= 0;

        boolean eligible = withinLimits && withinMargin && withinEffortRate;
        boolean requiresGuarantee = requestedAmount.compareTo(product.getPhysicalGuaranteeThreshold()) > 0;

        String validationMessage = null;
        if (!withinAmount) {
            validationMessage = String.format("Montante fora dos limites do produto (%s a %s MZN).",
                    product.getMinimumPrincipal().toPlainString(), product.getMaximumPrincipal().toPlainString());
        } else if (!withinPeriod) {
            validationMessage = String.format("Prazo fora dos limites do produto (%d a %d meses).",
                    product.getMinimumPaymentPeriod(), product.getMaximumPaymentPeriod());
        } else if (!withinMargin) {
            validationMessage = "Prestação mensal excede a margem consignável disponível.";
        } else if (!withinEffortRate) {
            validationMessage = String.format("Taxa de esforço (%.2f%%) excede o máximo permitido (%.2f%%) para %s.",
                    effortRate.doubleValue(), maxEffortRate.doubleValue(), product.getCreditType().getDescription());
        }

        return new SimulationResponse(
                requestedAmount,
                termMonths,
                product.getInterestRate(),
                insurance,
                stamp,
                processingFee,
                installment,
                totalCost,
                effortRate,
                maxEffortRate,
                eligible,
                withinLimits,
                requiresGuarantee,
                CreditParameterController.INSTITUTION_NAME,
                product.getCode(),
                product.getDescription(),
                product.getCreditType().getCode(),
                product.getCreditType().getDescription(),
                validationMessage
        );
    }

    @Operation(summary = "Simular Crédito Consignado FAE (Parametrizado Banco Smart)",
            description = "Calcula prestação mensal, seguro, imposto de selo, comissão, taxa de esforço, limites do produto e elegibilidade.")
    @PostMapping("/simulations")
    public ResponseEntity<ApiResponse<SimulationResponse>> simulate(@Valid @RequestBody SimulationRequest req) {
        CreditProductEntity product;
        try {
            product = resolveProduct(req.productCode(), req.creditTypeId());
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(ApiResponse.error(ex.getMessage()));
        }

        if (product != null) {
            SimulationResponse res = buildProductSimulation(
                    product, req.requestedAmountMzn(), req.termMonths(),
                    req.availableMarginMzn(), req.monthlySalaryMzn()
            );
            return ResponseEntity.ok(ApiResponse.ok(
                    "Simulação calculada com produto parametrizado do Banco Smart (" + product.getDescription() + ").", res));
        }

        // Fallback legado caso não haja produtos na tabela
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
                insurance, stamp, BigDecimal.ZERO, installment, totalCost,
                BigDecimal.ZERO, new BigDecimal("35.00"), eligible, true, requiresGuarantee,
                CreditParameterController.INSTITUTION_NAME, "CONSIGNADO_FAE_DEFAULT", "Crédito Consignado FAE",
                "CONSUMO", "Crédito Consumo", eligible ? null : "Prestação acima da margem disponível."
        );
        return ResponseEntity.ok(ApiResponse.ok("Simulação calculada com taxas parametrizadas do Banco Smart.", res));
    }

    @Operation(summary = "Simular Todas as Opções Elegíveis do Banco Smart (Estilo SNCB)",
            description = "Avalia todos os produtos activos do Banco Smart (filtrados por tipo de crédito opcional) e devolve as simulações ordenadas pela menor prestação.")
    @PostMapping("/simulations/options")
    public ResponseEntity<ApiResponse<List<SimulationResponse>>> simulateOptions(@Valid @RequestBody SimulationRequest req) {
        List<CreditProductEntity> candidates = req.creditTypeId() != null
                ? productRepo.findByCreditType_IdAndActiveTrueAndMaximumPaymentPeriodGreaterThanEqualOrderByInterestRateAsc(
                req.creditTypeId(), req.termMonths())
                : productRepo.findByActiveTrueOrderByIdAsc();

        List<SimulationResponse> simulations = candidates.stream()
                .filter(p -> p.getCreditType().isActive())
                .map(p -> buildProductSimulation(
                        p, req.requestedAmountMzn(), req.termMonths(),
                        req.availableMarginMzn(), req.monthlySalaryMzn()))
                .sorted(Comparator.comparing(SimulationResponse::eligibleWithinMargin).reversed()
                        .thenComparing(SimulationResponse::monthlyInstallmentMzn))
                .toList();

        return ResponseEntity.ok(ApiResponse.ok(
                "Opções de crédito Banco Smart calculadas com sucesso.", simulations));
    }

    @Operation(summary = "Actualizar Taxas Padrão (Legado Backoffice)", description = "Actualiza juro anual, seguro, imposto de selo e limiar de garantia física (Requer ROLE_ADMIN).")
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

        CreditProductEntity product = resolveProduct(req.productCode(), null);
        BigDecimal annualRate = product != null ? product.getInterestRate() : getDefaultRates().getAnnualRatePercent();
        BigDecimal guaranteeThreshold = product != null
                ? product.getPhysicalGuaranteeThreshold()
                : getDefaultRates().getPhysicalGuaranteeThreshold();

        BigDecimal installment = computeInstallment(req.requestedAmountMzn(), annualRate, req.termMonths());
        boolean requiresGuarantee = req.requestedAmountMzn().compareTo(guaranteeThreshold) > 0;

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
                "Triagem AML/KYC aprovada, fixação preventiva registada e Link Web gerado para o FAE.", saved));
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

    @Operation(summary = "[Interno] Aplicar Decisão do FAE", description = "Callback interno chamado após confirmação via Biometria + OTP.")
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

    @Operation(summary = "[Interno] Marcar Pedido como Desembolsado", description = "Callback interno chamado pelo smart-payments após desembolso concluído.")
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
                    integrationClient.publishAudit("CREDIT_DISBURSED", "smart-payments", RbacHelper.ROLE_INTERNAL,
                            saved.getNuit(), saved.getApplicationId(), "Desembolso concluído: " + req.disbursementId());
                    return ResponseEntity.ok(ApiResponse.ok("Pedido marcado como desembolsado.", saved));
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
