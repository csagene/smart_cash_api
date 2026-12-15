package mz.co.bancosmart.disbursement.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import mz.co.bancosmart.common.dto.ApiResponse;
import mz.co.bancosmart.common.enums.CreditApplicationStatus;
import mz.co.bancosmart.common.enums.DisbursementChannel;
import mz.co.bancosmart.disbursement.domain.DisbursementEntity;
import mz.co.bancosmart.disbursement.repository.DisbursementRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/disbursements")
public class DisbursementController {

    private final DisbursementRepository repository;

    public DisbursementController(DisbursementRepository repository) {
        this.repository = repository;
    }

    public record DisbursementRequest(
            @NotBlank String applicationId,
            @NotBlank String faeNuit,
            @NotBlank String destinationHolderNuit,
            @NotNull BigDecimal amountMzn,
            @NotNull DisbursementChannel channel,
            @NotBlank String destinationReference
    ) {}

    @GetMapping
    public ResponseEntity<ApiResponse<List<DisbursementEntity>>> listForReconciliation() {
        return ResponseEntity.ok(ApiResponse.ok("Desembolsos para reconciliação.", repository.findAll()));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<DisbursementEntity>> disburse(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody DisbursementRequest req) {

        var existing = repository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return ResponseEntity.ok(ApiResponse.ok("Transacção idempotente recuperada.", existing.get()));
        }

        if (!req.faeNuit().equals(req.destinationHolderNuit())) {
            return ResponseEntity.status(403)
                    .body(ApiResponse.error("Desembolso bloqueado: a conta/carteira de destino deve pertencer ao NUIT do FAE."));
        }

        DisbursementEntity entity = new DisbursementEntity();
        entity.setDisbursementId("DSB-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        entity.setIdempotencyKey(idempotencyKey);
        entity.setApplicationId(req.applicationId());
        entity.setFaeNuit(req.faeNuit());
        entity.setChannel(req.channel());
        entity.setDestinationReference(req.destinationReference());
        entity.setAmountMzn(req.amountMzn());
        entity.setStatus(CreditApplicationStatus.DISBURSED);

        DisbursementEntity saved = repository.save(entity);
        return ResponseEntity.ok(ApiResponse.ok("Desembolso executado com sucesso via " + req.channel(), saved));
    }
}
