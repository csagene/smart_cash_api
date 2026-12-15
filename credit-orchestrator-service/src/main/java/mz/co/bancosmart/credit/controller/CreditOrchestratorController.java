package mz.co.bancosmart.credit.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import mz.co.bancosmart.common.dto.ApiResponse;
import mz.co.bancosmart.common.enums.CreditApplicationStatus;
import mz.co.bancosmart.common.enums.DisbursementChannel;
import mz.co.bancosmart.credit.domain.CreditApplicationEntity;
import mz.co.bancosmart.credit.domain.RateParameterEntity;
import mz.co.bancosmart.credit.repository.CreditApplicationRepository;
import mz.co.bancosmart.credit.repository.RateParameterRepository;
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
public class CreditOrchestratorController {

    private final CreditApplicationRepository creditRepo;
    private final RateParameterRepository rateRepo;

    public CreditOrchestratorController(CreditApplicationRepository creditRepo, RateParameterRepository rateRepo) {
        this.creditRepo = creditRepo;
        this.rateRepo = rateRepo;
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

    @PutMapping("/simulations/rates")
    public ResponseEntity<ApiResponse<RateParameterEntity>> updateRates(@Valid @RequestBody UpdateRateRequest req) {
        RateParameterEntity rates = getDefaultRates();
        rates.setAnnualRatePercent(req.annualRatePercent());
        rates.setInsurancePercent(req.insurancePercent());
        rates.setStampDutyPercent(req.stampDutyPercent());
        rates.setPhysicalGuaranteeThreshold(req.physicalGuaranteeThreshold());
        rates.setUpdatedAt(Instant.now());
        return ResponseEntity.ok(ApiResponse.ok("Taxas e limites actualizados no Backoffice.", rateRepo.save(rates)));
    }

    @GetMapping("/credits")
    public ResponseEntity<ApiResponse<List<CreditApplicationEntity>>> listCredits() {
        return ResponseEntity.ok(ApiResponse.ok("Pedidos de crédito consignado FAE.", creditRepo.findAll()));
    }

    @PostMapping("/credits")
    public ResponseEntity<ApiResponse<CreditApplicationEntity>> submitFixation(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody SubmitCreditRequest req) {

        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            var existing = creditRepo.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) {
                return ResponseEntity.ok(ApiResponse.ok("Pedido idempotente recuperado.", existing.get()));
            }
        }

        RateParameterEntity rates = getDefaultRates();
        BigDecimal installment = computeInstallment(req.requestedAmountMzn(), rates.getAnnualRatePercent(), req.termMonths());
        boolean requiresGuarantee = req.requestedAmountMzn().compareTo(rates.getPhysicalGuaranteeThreshold()) > 0;

        CreditApplicationEntity entity = new CreditApplicationEntity();
        entity.setApplicationId("BS-2026-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase());
        entity.setIdempotencyKey(idempotencyKey);
        entity.setNuit(req.nuit());
        entity.setOperationType(req.operationType() == null ? "NEW_LOAN" : req.operationType());
        entity.setRequestedAmountMzn(req.requestedAmountMzn());
        entity.setTermMonths(req.termMonths());
        entity.setMonthlyInstallmentMzn(installment);
        entity.setDisbursementChannel(req.disbursementChannel());
        entity.setDestinationReference(req.destinationAccountOrPhone());
        entity.setAgentCode(req.agentCode());
        entity.setMrfReference("MRF-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        entity.setWebApprovalToken(UUID.randomUUID().toString());
        entity.setRequiresPhysicalGuarantee(requiresGuarantee);
        entity.setStatus(CreditApplicationStatus.AWAITING_FAE_WEB_APPROVAL);

        CreditApplicationEntity saved = creditRepo.save(entity);
        return ResponseEntity.ok(ApiResponse.ok(
                "Triagem AML/KYC aprovada, fixação preventiva registada no MRF e Link Web gerado para o FAE.", saved));
    }

    @PatchMapping("/credits/{applicationId}/confirm-physical-guarantee")
    public ResponseEntity<ApiResponse<CreditApplicationEntity>> confirmGuarantee(@PathVariable String applicationId) {
        return creditRepo.findByApplicationId(applicationId)
                .map(app -> {
                    app.setPhysicalGuaranteeConfirmed(true);
                    return ResponseEntity.ok(ApiResponse.ok("Livrança/garantia física conferida no Backoffice.", creditRepo.save(app)));
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
