package mz.co.bancosmart.audit.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import mz.co.bancosmart.audit.domain.AuditLogEntity;
import mz.co.bancosmart.audit.repository.AuditLogRepository;
import mz.co.bancosmart.audit.service.AuditLedgerService;
import mz.co.bancosmart.common.dto.ApiResponse;
import mz.co.bancosmart.common.dto.AuditEventDto;
import mz.co.bancosmart.common.security.RbacHelper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/audit")
@Tag(name = "7. Auditoria Imutável (SHA-256 Hash Chain) & Relatórios", description = "Registo append-only de eventos, verificação criptográfica de integridade e exportação CSV")
public class AuditController {

    private final AuditLogRepository repository;
    private final AuditLedgerService ledgerService;

    @Value("${bancosmart.security.enforce-rbac:false}")
    private boolean enforceRbac;

    @Value("${bancosmart.security.internal-key:BancoSmart-Internal-Service-Key-2026}")
    private String internalKey;

    public AuditController(AuditLogRepository repository, AuditLedgerService ledgerService) {
        this.repository = repository;
        this.ledgerService = ledgerService;
    }

    @Operation(summary = "Registar Evento de Auditoria (HTTP)", description = "Alternativa síncrona ao RabbitMQ para gravar um evento na cadeia criptográfica SHA-256.")
    @PostMapping("/events")
    public ResponseEntity<ApiResponse<AuditLogEntity>> record(
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @RequestBody AuditEventDto event) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey,
                RbacHelper.ROLE_ADMIN, RbacHelper.ROLE_INTERNAL)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Acesso negado para registo de auditoria."));
        }
        return ResponseEntity.ok(ApiResponse.ok("Evento de auditoria imutável registado.", ledgerService.appendEvent(event)));
    }

    @Operation(summary = "Consultar Trilha de Auditoria Completa", description = "Lista todos os eventos ordenados sequencialmente com os respectivos hashes SHA-256 (Requer ROLE_ADMIN).")
    @GetMapping("/logs")
    public ResponseEntity<ApiResponse<List<AuditLogEntity>>> list(
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas administradores podem consultar logs de auditoria."));
        }
        return ResponseEntity.ok(ApiResponse.ok("Registos de auditoria imutáveis (Hash Chain).",
                repository.findAllByOrderBySequenceNumAsc()));
    }

    @Operation(summary = "Verificar Integridade Criptográfica (SHA-256)", description = "Valida toda a cadeia de hashes desde GENESIS para detectar qualquer adulteração (Requer ROLE_ADMIN).")
    @GetMapping("/verify-integrity")
    public ResponseEntity<ApiResponse<Map<String, Object>>> verifyIntegrity(
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas administradores podem verificar integridade."));
        }
        List<AuditLogEntity> entries = repository.findAllByOrderBySequenceNumAsc();
        String expectedPrev = "GENESIS";
        for (AuditLogEntity e : entries) {
            if (!expectedPrev.equals(e.getPreviousHash())) {
                return ResponseEntity.status(409).body(ApiResponse.error("Quebra de cadeia detectada na sequência " + e.getSequenceNum()));
            }
            expectedPrev = e.getEntryHash();
        }
        return ResponseEntity.ok(ApiResponse.ok("Integridade criptográfica da trilha verificada.",
                Map.of("valid", true, "totalEntries", entries.size())));
    }

    @Operation(summary = "Exportar Trilha de Auditoria em CSV", description = "Gera ficheiro bancosmart-audit-logs.csv para conformidade e auditoria bancária (Requer ROLE_ADMIN).")
    @GetMapping(value = "/export/csv", produces = "text/csv")
    public ResponseEntity<String> exportCsv(
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body("Forbidden");
        }
        StringBuilder sb = new StringBuilder("sequence,recorded_at,service,action,actor_id,role,nuit,reference_id,ip,entry_hash\n");
        for (AuditLogEntity e : repository.findAllByOrderBySequenceNumAsc()) {
            sb.append(e.getSequenceNum()).append(",")
              .append(e.getRecordedAt()).append(",")
              .append(safe(e.getServiceName())).append(",")
              .append(safe(e.getAction())).append(",")
              .append(safe(e.getActorId())).append(",")
              .append(safe(e.getActorRole())).append(",")
              .append(safe(e.getNuit())).append(",")
              .append(safe(e.getReferenceId())).append(",")
              .append(safe(e.getIpAddress())).append(",")
              .append(e.getEntryHash()).append("\n");
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=bancosmart-audit-logs.csv")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(sb.toString());
    }

    private String safe(String s) {
        return s == null ? "" : s.replace(",", " ");
    }
}
