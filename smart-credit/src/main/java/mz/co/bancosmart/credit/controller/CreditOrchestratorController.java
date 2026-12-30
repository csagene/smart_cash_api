package mz.co.bancosmart.credit.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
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
import mz.co.bancosmart.common.enums.DocumentType;
import mz.co.bancosmart.common.security.RbacHelper;
import mz.co.bancosmart.credit.domain.AmlKycScreeningEntity;
import mz.co.bancosmart.credit.domain.CreditApplicationEntity;
import mz.co.bancosmart.credit.domain.CreditProductEntity;
import mz.co.bancosmart.credit.domain.DocumentSubmissionEntity;
import mz.co.bancosmart.credit.domain.FixationPollHistoryEntity;
import mz.co.bancosmart.credit.domain.RateParameterEntity;
import mz.co.bancosmart.credit.integration.BankEcosystemAdapter;
import mz.co.bancosmart.credit.integration.BankReferenceGenerator;
import mz.co.bancosmart.credit.integration.CreditIntegrationClient;
import mz.co.bancosmart.credit.integration.FixationGatewayClient;
import mz.co.bancosmart.credit.integration.FixationResponsePollingTask;
import mz.co.bancosmart.credit.repository.AmlKycScreeningRepository;
import mz.co.bancosmart.credit.repository.CreditApplicationRepository;
import mz.co.bancosmart.credit.repository.CreditProductRepository;
import mz.co.bancosmart.credit.repository.DocumentSubmissionRepository;
import mz.co.bancosmart.credit.repository.FixationPollHistoryRepository;
import mz.co.bancosmart.credit.repository.RateParameterRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
    private final BankReferenceGenerator bankReferenceGenerator;
    private final FixationGatewayClient fixationGatewayClient;
    private final FixationResponsePollingTask fixationPollingTask;
    private final FixationPollHistoryRepository fixationHistoryRepo;
    private final DocumentSubmissionRepository docRepo;
    private final ObjectMapper objectMapper;

    @Value("${bancosmart.security.enforce-rbac:false}")
    private boolean enforceRbac;

    @Value("${bancosmart.security.internal-key:BancoSmart-Internal-Service-Key-2026}")
    private String internalKey;

    public CreditOrchestratorController(CreditApplicationRepository creditRepo,
                                        RateParameterRepository rateRepo,
                                        CreditProductRepository productRepo,
                                        CreditIntegrationClient integrationClient,
                                        BankEcosystemAdapter bankAdapter,
                                        AmlKycScreeningRepository amlRepo,
                                        BankReferenceGenerator bankReferenceGenerator,
                                        FixationGatewayClient fixationGatewayClient,
                                        FixationResponsePollingTask fixationPollingTask,
                                        FixationPollHistoryRepository fixationHistoryRepo,
                                        DocumentSubmissionRepository docRepo,
                                        ObjectMapper objectMapper) {
        this.creditRepo = creditRepo;
        this.rateRepo = rateRepo;
        this.productRepo = productRepo;
        this.integrationClient = integrationClient;
        this.bankAdapter = bankAdapter;
        this.amlRepo = amlRepo;
        this.bankReferenceGenerator = bankReferenceGenerator;
        this.fixationGatewayClient = fixationGatewayClient;
        this.fixationPollingTask = fixationPollingTask;
        this.fixationHistoryRepo = fixationHistoryRepo;
        this.docRepo = docRepo;
        this.objectMapper = objectMapper;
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
            String productCode,
            String creditCode
    ) {
        public SubmitCreditRequest(String nuit, BigDecimal requestedAmountMzn, int termMonths,
                                   DisbursementChannel disbursementChannel, String destinationAccountOrPhone,
                                   String operationType, String agentCode) {
            this(nuit, requestedAmountMzn, termMonths, disbursementChannel, destinationAccountOrPhone,
                    operationType, agentCode, null, null);
        }
    }

    public record BankDecisionRequest(
            @NotBlank String decision,
            String notes,
            String creditCodeOverride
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

    @Operation(summary = "Listar Histórico de Pedidos de Crédito", description = "Consulta pedidos de crédito do Banco Smart, com filtro opcional por estado (ex.: PENDING_BANK_APPROVAL).")
    @GetMapping("/credits")
    public ResponseEntity<ApiResponse<List<CreditApplicationEntity>>> listCredits(
            @RequestParam(required = false) CreditApplicationStatus status) {
        List<CreditApplicationEntity> list = status != null
                ? creditRepo.findByStatusOrderByCreatedAtDesc(status)
                : creditRepo.findAllByOrderByCreatedAtDesc();
        return ResponseEntity.ok(ApiResponse.ok("Pedidos de crédito consignado FAE.", list));
    }

    @Operation(summary = "Listar Pedidos Pendentes de Aprovação do Banco (Backoffice Web)",
            description = "Devolve a fila de pedidos submetidos pelos FAEs (com Código de Crédito) a aguardar aprovação do Banco Smart.")
    @GetMapping("/credits/pending-bank-approval")
    public ResponseEntity<ApiResponse<List<CreditApplicationEntity>>> listPendingBankApproval(
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey) {
        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey,
                RbacHelper.ROLE_ADMIN, RbacHelper.ROLE_BANK_OFFICER)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Acesso restrito ao Backoffice do Banco Smart."));
        }
        return ResponseEntity.ok(ApiResponse.ok(
                "Pedidos pendentes de aprovação do Banco Smart.",
                creditRepo.findByStatusOrderByCreatedAtDesc(CreditApplicationStatus.PENDING_BANK_APPROVAL)
        ));
    }

    @Operation(summary = "Submeter Pedido de Crédito com Código de Crédito (JSON)",
            description = "Executa triagem AML/KYC obrigatória, associa o Código de Crédito (Token SCAD) enviado pelo FAE e grava o pedido no estado PENDING_BANK_APPROVAL para aprovação no Portal Web do Banco Smart.")
    @PostMapping(value = "/credits", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<CreditApplicationEntity>> submitFixation(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ID, required = false) String actorId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @Valid @RequestBody SubmitCreditRequest req) {
        return processCreditSubmission(idempotencyKey, actorId, role, reqInternalKey, req, null, null);
    }

    @Operation(summary = "Submeter Pedido de Crédito com Anexos num Único Pedido (Multipart Form-Data)",
            description = "Permite ao Mobile enviar os dados do pedido (via campo JSON 'payload' ou campos individuais) juntamente com os documentos anexados (Foto PNG/JPG, PDF, DOCX) numa única chamada HTTP.")
    @PostMapping(value = "/credits", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<CreditApplicationEntity>> submitFixationWithAttachments(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ID, required = false) String actorId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @RequestParam(value = "payload", required = false) String payloadJson,
            @RequestParam(value = "nuit", required = false) String nuit,
            @RequestParam(value = "requestedAmountMzn", required = false) BigDecimal requestedAmountMzn,
            @RequestParam(value = "termMonths", required = false) Integer termMonths,
            @RequestParam(value = "disbursementChannel", required = false) DisbursementChannel disbursementChannel,
            @RequestParam(value = "destinationAccountOrPhone", required = false) String destinationAccountOrPhone,
            @RequestParam(value = "operationType", required = false) String operationType,
            @RequestParam(value = "agentCode", required = false) String agentCode,
            @RequestParam(value = "productCode", required = false) String productCode,
            @RequestParam(value = "creditCode", required = false) String creditCode,
            @RequestParam(value = "documentTypes", required = false) List<String> documentTypes,
            @RequestPart(value = "files", required = false) List<MultipartFile> files) {

        SubmitCreditRequest req;
        try {
            if (payloadJson != null && !payloadJson.isBlank()) {
                req = objectMapper.readValue(payloadJson, SubmitCreditRequest.class);
            } else {
                if (nuit == null || nuit.isBlank() || requestedAmountMzn == null || termMonths == null
                        || termMonths < 1 || disbursementChannel == null
                        || destinationAccountOrPhone == null || destinationAccountOrPhone.isBlank()) {
                    return ResponseEntity.badRequest().body(ApiResponse.error(
                            "Campos obrigatórios em falta: informe 'payload' (JSON) ou nuit, requestedAmountMzn, termMonths, disbursementChannel e destinationAccountOrPhone."));
                }
                req = new SubmitCreditRequest(
                        nuit.trim(),
                        requestedAmountMzn,
                        termMonths,
                        disbursementChannel,
                        destinationAccountOrPhone.trim(),
                        operationType,
                        agentCode,
                        productCode,
                        creditCode
                );
            }
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Payload inválido: " + ex.getMessage()));
        }

        return processCreditSubmission(idempotencyKey, actorId, role, reqInternalKey, req, files, documentTypes);
    }

    private ResponseEntity<ApiResponse<CreditApplicationEntity>> processCreditSubmission(
            String idempotencyKey,
            String actorId,
            String role,
            String reqInternalKey,
            SubmitCreditRequest req,
            List<MultipartFile> files,
            List<String> documentTypes) {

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
        entity.setProductCode(product != null ? product.getCode() : req.productCode());
        entity.setCreditCode(req.creditCode() != null ? req.creditCode().trim() : null);
        entity.setCreditCodeValidated(false);
        entity.setRequestedAmountMzn(req.requestedAmountMzn());
        entity.setTermMonths(req.termMonths());
        entity.setMonthlyInstallmentMzn(installment);
        entity.setDisbursementChannel(req.disbursementChannel());
        entity.setDestinationReference(req.destinationAccountOrPhone());
        entity.setAgentCode(req.agentCode());
        entity.setMrfReference(scvdOrderRef);
        entity.setBankReference(bankReferenceGenerator.generate(req.nuit()));
        entity.setFixationStartDate(bankReferenceGenerator.computeStartDateMmYyyy());
        entity.setFixationEndDate(bankReferenceGenerator.computeEndDateMmYyyy(req.termMonths()));
        entity.setFixationGatewayStatus("NOT_SENT");
        entity.setWebApprovalToken(UUID.randomUUID().toString());
        entity.setRequiresPhysicalGuarantee(requiresGuarantee);
        entity.setStatus(CreditApplicationStatus.PENDING_BANK_APPROVAL);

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

        int attachedCount = 0;
        if (files != null && !files.isEmpty()) {
            for (int i = 0; i < files.size(); i++) {
                MultipartFile file = files.get(i);
                if (file == null || file.isEmpty()) {
                    continue;
                }
                try {
                    byte[] bytes = file.getBytes();
                    String sha256 = sha256Hex(bytes);
                    String filename = file.getOriginalFilename() != null && !file.getOriginalFilename().isBlank()
                            ? file.getOriginalFilename()
                            : "documento_" + (i + 1) + ".pdf";
                    DocumentType docType = resolveDocumentType(
                            (documentTypes != null && i < documentTypes.size()) ? documentTypes.get(i) : null,
                            filename
                    );
                    String contentType = resolveContentType(file.getContentType(), filename);
                    BankEcosystemAdapter.GedUploadResult gedResult = bankAdapter.uploadToGed(
                            saved.getApplicationId(), saved.getNuit(), docType, filename, contentType, bytes, sha256);

                    DocumentSubmissionEntity doc = new DocumentSubmissionEntity();
                    doc.setApplicationId(saved.getApplicationId());
                    doc.setNuit(saved.getNuit());
                    doc.setDocumentType(docType);
                    doc.setOriginalFilename(filename);
                    doc.setContentType(contentType);
                    doc.setFileSizeBytes(bytes.length);
                    doc.setSha256Checksum(sha256);
                    doc.setGedDocumentId(gedResult.gedDocumentId());
                    doc.setGedStatus(gedResult.status());
                    doc.setUploadedBy(actorId != null ? actorId : saved.getNuit());
                    doc.setFileContent(bytes);
                    docRepo.save(doc);
                    attachedCount++;
                } catch (IOException ex) {
                    return ResponseEntity.status(400).body(ApiResponse.error(
                            "Falha ao processar anexo '" + file.getOriginalFilename() + "': " + ex.getMessage()));
                }
            }
        }

        integrationClient.publishAudit(
                "CREDIT_SUBMITTED_PENDING_BANK",
                actorId != null ? actorId : (req.agentCode() != null ? req.agentCode() : req.nuit()),
                role != null ? role : (req.agentCode() != null ? RbacHelper.ROLE_SUPPORT_AGENT : RbacHelper.ROLE_FAE),
                saved.getNuit(),
                saved.getApplicationId(),
                "Pedido submetido com código de crédito (" + saved.getCreditCode() + ") e " + attachedCount
                        + " anexo(s), colocado em PENDING_BANK_APPROVAL."
        );

        String successMsg = attachedCount > 0
                ? "Pedido submetido com sucesso (" + attachedCount + " anexo(s)) e aguarda aprovação do Banco Smart."
                : "Pedido submetido com sucesso e aguarda aprovação do Banco Smart no Portal Web.";
        return ResponseEntity.ok(ApiResponse.ok(successMsg, saved));
    }

    private DocumentType resolveDocumentType(String rawType, String filename) {
        if (rawType != null && !rawType.isBlank()) {
            try {
                return DocumentType.valueOf(rawType.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                // fallback para detecção pelo nome do ficheiro
            }
        }
        String lower = filename != null ? filename.toLowerCase(Locale.ROOT) : "";
        if (lower.contains("nuit")) return DocumentType.NUIT;
        if (lower.contains("bi") || lower.contains("identidade")) return DocumentType.BI;
        if (lower.contains("salario") || lower.contains("declaracao") || lower.contains("rendimento")) {
            return DocumentType.INCOME_DECLARATION;
        }
        if (lower.contains("extrato") || lower.contains("extracto") || lower.contains("nib")) {
            return DocumentType.BANK_STATEMENT;
        }
        return DocumentType.OTHER;
    }

    private String resolveContentType(String rawContentType, String filename) {
        if (rawContentType != null && !rawContentType.isBlank()
                && !MediaType.APPLICATION_OCTET_STREAM_VALUE.equalsIgnoreCase(rawContentType)) {
            return rawContentType;
        }
        String lower = filename != null ? filename.toLowerCase(Locale.ROOT) : "";
        if (lower.endsWith(".pdf")) return MediaType.APPLICATION_PDF_VALUE;
        if (lower.endsWith(".png")) return MediaType.IMAGE_PNG_VALUE;
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return MediaType.IMAGE_JPEG_VALUE;
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".docx")) return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        if (lower.endsWith(".doc")) return "application/msword";
        return MediaType.APPLICATION_OCTET_STREAM_VALUE;
    }

    private String sha256Hex(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    @Operation(summary = "Aprovar ou Rejeitar Pedido no Portal Web do Banco Smart (Encaminha com Código de Crédito)",
            description = "Ao aprovar, o Banco Smart valida e encaminha o pedido juntamente com o Código de Crédito (Token SCAD) e liberta o processo para desembolso (Requer ROLE_ADMIN ou ROLE_BANK_OFFICER).")
    @PostMapping("/credits/{applicationId}/bank-decision")
    public ResponseEntity<ApiResponse<CreditApplicationEntity>> applyBankDecision(
            @PathVariable String applicationId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ID, required = false) String actorId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @Valid @RequestBody BankDecisionRequest req) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey,
                RbacHelper.ROLE_ADMIN, RbacHelper.ROLE_BANK_OFFICER)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas operadores do Banco Smart podem aprovar ou rejeitar pedidos."));
        }

        CreditApplicationEntity app = creditRepo.findByApplicationId(applicationId).orElse(null);
        if (app == null) {
            return ResponseEntity.notFound().build();
        }

        String approver = actorId != null ? actorId : "bank-officer";
        app.setBankApprovedBy(approver);
        app.setBankApprovedAt(Instant.now());
        app.setBankDecisionNotes(req.notes());

        if ("REJECT".equalsIgnoreCase(req.decision())) {
            app.setStatus(CreditApplicationStatus.REJECTED_BY_BANK);
            CreditApplicationEntity saved = creditRepo.save(app);
            integrationClient.publishAudit("CREDIT_REJECTED_BY_BANK", approver,
                    role != null ? role : RbacHelper.ROLE_BANK_OFFICER,
                    saved.getNuit(), saved.getApplicationId(),
                    "Pedido rejeitado pelo Banco Smart: " + (req.notes() != null ? req.notes() : "Sem observações"));
            return ResponseEntity.ok(ApiResponse.ok("Pedido rejeitado pelo Banco Smart.", saved));
        }

        if (app.getBankReference() == null || app.getBankReference().isBlank()) {
            app.setBankReference(bankReferenceGenerator.generate(app.getNuit()));
        }
        if (app.getFixationStartDate() == null || app.getFixationStartDate().isBlank()) {
            app.setFixationStartDate(bankReferenceGenerator.computeStartDateMmYyyy());
        }
        if (app.getFixationEndDate() == null || app.getFixationEndDate().isBlank()) {
            app.setFixationEndDate(bankReferenceGenerator.computeEndDateMmYyyy(app.getTermMonths()));
        }

        String codeToForward = (req.creditCodeOverride() != null && !req.creditCodeOverride().isBlank())
                ? req.creditCodeOverride().trim()
                : app.getCreditCode();

        if (codeToForward != null && !codeToForward.isBlank()) {
            app.setCreditCode(codeToForward);
            if (fixationGatewayClient.isEnabled()) {
                FixationGatewayClient.FixationSubmitResult gwResult = fixationGatewayClient.submitFixationRequest(app);
                if (!gwResult.success()) {
                    app.setFixationGatewayStatus("ERROR");
                    app.setFixationStatusCode(gwResult.statusCode());
                    app.setFixationGatewayMessage(gwResult.message());
                    creditRepo.save(app);
                    return ResponseEntity.status(502)
                            .body(ApiResponse.error("Falha ao enviar pedido de fixação ao Gateway: " + gwResult.message()));
                }
                app.setCreditCodeValidated(true);
                app.setGatewayBusinessCode(gwResult.businessCode());
                app.setFixationStatusCode(gwResult.statusCode());
                app.setFixationGatewayStatus("SUBMITTED");
                app.setFixationGatewayMessage(gwResult.message());
                app.setFixationSubmittedAt(Instant.now());
                app.setStatus(CreditApplicationStatus.FORWARDED_WITH_CREDIT_CODE);
            } else {
                var scadValidation = integrationClient.validateAndConsumeCreditCode(codeToForward);
                if (scadValidation == null || !scadValidation.valid()) {
                    return ResponseEntity.status(400)
                            .body(ApiResponse.error("Código de Crédito (Token) inválido, expirado ou já consumido."));
                }
                app.setCreditCodeValidated(true);
                app.setFixationGatewayStatus("SUBMITTED");
                app.setFixationStatusCode("01");
                app.setFixationGatewayMessage("Encaminhado em modo local (FIXATION_GATEWAY_ENABLED=false).");
                app.setFixationSubmittedAt(Instant.now());
                app.setStatus(CreditApplicationStatus.FORWARDED_WITH_CREDIT_CODE);
            }
        } else {
            app.setStatus(CreditApplicationStatus.APPROVED_BY_BANK);
        }

        CreditApplicationEntity saved = creditRepo.save(app);
        integrationClient.publishAudit("CREDIT_APPROVED_AND_FORWARDED_BY_BANK", approver,
                role != null ? role : RbacHelper.ROLE_BANK_OFFICER,
                saved.getNuit(), saved.getApplicationId(),
                "Pedido aprovado pelo Banco Smart e encaminhado (bankReference=" + saved.getBankReference()
                        + ", businessCode=" + saved.getGatewayBusinessCode() + ").");

        return ResponseEntity.ok(ApiResponse.ok(
                "Pedido aprovado pelo Banco Smart e encaminhado para fixação (Ref.: " + saved.getBankReference() + ").", saved));
    }

    @Operation(summary = "Consultar Respostas de Fixação no Gateway (Execução Manual)",
            description = "Dispara imediatamente a consulta a POST /gatewayapi/services/api/v1.0/response para todos os pedidos encaminhados que aguardam resposta de fixação.")
    @PostMapping("/credits/fixation/sync-responses")
    public ResponseEntity<ApiResponse<Map<String, Object>>> syncFixationResponses(
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey) {
        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey,
                RbacHelper.ROLE_ADMIN, RbacHelper.ROLE_BANK_OFFICER)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Sem permissão para sincronizar respostas de fixação."));
        }
        Map<String, Object> summary = fixationPollingTask.syncPendingResponsesNow("MANUAL");
        return ResponseEntity.ok(ApiResponse.ok("Sincronização de respostas de fixação concluída.", summary));
    }

    @Operation(summary = "Consultar Histórico de Verificações de Fixação por Pedido",
            description = "Retorna todas as consultas automáticas (2 em 2 min) e manuais realizadas para um pedido de crédito.")
    @GetMapping("/credits/{applicationId}/fixation-history")
    public ResponseEntity<ApiResponse<List<FixationPollHistoryEntity>>> listFixationHistory(
            @PathVariable String applicationId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey) {
        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey,
                RbacHelper.ROLE_ADMIN, RbacHelper.ROLE_BANK_OFFICER, RbacHelper.ROLE_SUPPORT_AGENT)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Sem permissão para consultar histórico de fixação."));
        }
        return ResponseEntity.ok(ApiResponse.ok("Histórico de verificações de fixação.",
                fixationHistoryRepo.findByApplicationIdOrderByPolledAtDesc(applicationId)));
    }

    @Operation(summary = "Simular Confirmação de Fixação (Estado FIXED)",
            description = "Coloca um pedido no estado FIXED (statusCode=02) e regista no histórico de verificações para simular o alerta e o desembolso individual ou em massa.")
    @PostMapping("/credits/{applicationId}/fixation/simulate-fixed")
    public ResponseEntity<ApiResponse<CreditApplicationEntity>> simulateFixationFixed(
            @PathVariable String applicationId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ID, required = false) String actorId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey,
                RbacHelper.ROLE_ADMIN, RbacHelper.ROLE_BANK_OFFICER)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Sem permissão para simular confirmação de fixação."));
        }

        return creditRepo.findByApplicationId(applicationId)
                .map(app -> {
                    if (app.getBankReference() == null || app.getBankReference().isBlank()) {
                        app.setBankReference(bankReferenceGenerator.generate(app.getNuit()));
                    }
                    if (app.getFixationStartDate() == null || app.getFixationStartDate().isBlank()) {
                        app.setFixationStartDate(bankReferenceGenerator.computeStartDateMmYyyy());
                    }
                    if (app.getFixationEndDate() == null || app.getFixationEndDate().isBlank()) {
                        app.setFixationEndDate(bankReferenceGenerator.computeEndDateMmYyyy(app.getTermMonths()));
                    }
                    if (app.getGatewayBusinessCode() == null || app.getGatewayBusinessCode().isBlank()) {
                        app.setGatewayBusinessCode(UUID.randomUUID().toString());
                    }
                    if (app.getFixationSubmittedAt() == null) {
                        app.setFixationSubmittedAt(Instant.now());
                    }
                    app.setCreditCodeValidated(true);
                    app.setStatus(CreditApplicationStatus.MRF_CONFIRMED);
                    app.setFixationGatewayStatus("FIXED");
                    app.setFixationStatusCode("02");
                    app.setFixationGatewayMessage("Desconto fixado com sucesso na folha salarial (pronto para desembolso).");
                    app.setFixationRespondedAt(Instant.now());
                    CreditApplicationEntity saved = creditRepo.save(app);

                    FixationPollHistoryEntity hist = new FixationPollHistoryEntity();
                    hist.setApplicationId(saved.getApplicationId());
                    hist.setBankReference(saved.getBankReference());
                    hist.setGatewayBusinessCode(saved.getGatewayBusinessCode());
                    hist.setStatusCode("02");
                    hist.setGatewayStatus("FIXED");
                    hist.setMessage("Desconto fixado com sucesso na folha salarial — pronto para desembolso.");
                    hist.setTriggerSource("SCHEDULED");
                    hist.setPolledAt(Instant.now());
                    fixationHistoryRepo.save(hist);

                    integrationClient.publishAudit(
                            "FIXATION_CONFIRMED_BY_GATEWAY",
                            actorId != null ? actorId : "admin",
                            role != null ? role : RbacHelper.ROLE_ADMIN,
                            saved.getNuit(),
                            saved.getApplicationId(),
                            "Fixação confirmada (statusCode=02, bankReference=" + saved.getBankReference() + ")."
                    );
                    return ResponseEntity.ok(ApiResponse.ok(
                            "Pedido marcado como Fixado com Sucesso (pronto para desembolso).", saved));
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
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
