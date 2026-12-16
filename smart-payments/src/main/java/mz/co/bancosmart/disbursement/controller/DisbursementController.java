package mz.co.bancosmart.disbursement.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import mz.co.bancosmart.common.dto.ApiResponse;
import mz.co.bancosmart.common.enums.CreditApplicationStatus;
import mz.co.bancosmart.common.enums.DisbursementChannel;
import mz.co.bancosmart.common.security.RbacHelper;
import mz.co.bancosmart.disbursement.domain.DisbursementEntity;
import mz.co.bancosmart.disbursement.integration.DisbursementIntegrationClient;
import mz.co.bancosmart.disbursement.repository.DisbursementRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/disbursements")
@Tag(name = "6. Desembolso Multi-Canal", description = "Transferência para Conta Banco Smart, NIB Interbancário, M-Pesa, e-Mola ou m-Kesh com validação obrigatória de titularidade NUIT")
public class DisbursementController {

    private final DisbursementRepository repository;
    private final DisbursementIntegrationClient integrationClient;

    @Value("${bancosmart.security.enforce-rbac:false}")
    private boolean enforceRbac;

    @Value("${bancosmart.security.internal-key:BancoSmart-Internal-Service-Key-2026}")
    private String internalKey;

    public DisbursementController(DisbursementRepository repository,
                                  DisbursementIntegrationClient integrationClient) {
        this.repository = repository;
        this.integrationClient = integrationClient;
    }

    public record DisbursementRequest(
            @NotBlank String applicationId,
            @NotBlank String faeNuit,
            @NotBlank String destinationHolderNuit,
            @NotNull BigDecimal amountMzn,
            @NotNull DisbursementChannel channel,
            @NotBlank String destinationReference
    ) {}

    @Operation(summary = "Listar Desembolsos para Reconciliação", description = "Retorna todos os desembolsos executados para reconciliação bancária (Requer ROLE_ADMIN).")
    @GetMapping
    public ResponseEntity<ApiResponse<List<DisbursementEntity>>> listForReconciliation(
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas administradores podem reconciliar desembolsos."));
        }
        return ResponseEntity.ok(ApiResponse.ok("Desembolsos para reconciliação.", repository.findAll()));
    }

    @Operation(summary = "Executar Desembolso (Com Idempotency-Key e Validação de Titularidade)", description = "Bloqueia automaticamente contas/carteiras de terceiros (NUIT diferente do FAE) e protege contra pagamentos duplicados.")
    @PostMapping
    public ResponseEntity<ApiResponse<DisbursementEntity>> disburse(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ID, required = false) String actorId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @Valid @RequestBody DisbursementRequest req) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey,
                RbacHelper.ROLE_ADMIN, RbacHelper.ROLE_INTERNAL)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Perfil sem permissão para executar desembolso."));
        }

        var existing = repository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return ResponseEntity.ok(ApiResponse.ok("Transacção idempotente recuperada.", existing.get()));
        }

        if (!req.faeNuit().equals(req.destinationHolderNuit())) {
            integrationClient.publishAudit("DISBURSEMENT_BLOCKED_OWNERSHIP",
                    actorId != null ? actorId : "system",
                    role != null ? role : RbacHelper.ROLE_INTERNAL,
                    req.faeNuit(), req.applicationId(),
                    "Tentativa bloqueada: titularidade de conta/carteira diferente do NUIT do FAE.");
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

        integrationClient.notifyCreditDisbursed(saved.getApplicationId(), saved.getDisbursementId(),
                saved.getChannel().name(), saved.getDestinationReference());
        integrationClient.publishAudit("DISBURSEMENT_EXECUTED",
                actorId != null ? actorId : "system",
                role != null ? role : RbacHelper.ROLE_INTERNAL,
                saved.getFaeNuit(), saved.getDisbursementId(),
                "Desembolso de " + saved.getAmountMzn() + " MZN via " + saved.getChannel());

        return ResponseEntity.ok(ApiResponse.ok("Desembolso executado com sucesso via " + req.channel(), saved));
    }
}
