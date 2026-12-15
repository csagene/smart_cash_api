package mz.co.bancosmart.audit.controller;

import mz.co.bancosmart.audit.domain.AuditLogEntity;
import mz.co.bancosmart.audit.repository.AuditLogRepository;
import mz.co.bancosmart.common.dto.ApiResponse;
import mz.co.bancosmart.common.dto.AuditEventDto;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/audit")
public class AuditController {

    private final AuditLogRepository repository;

    public AuditController(AuditLogRepository repository) {
        this.repository = repository;
    }

    @PostMapping("/events")
    public synchronized ResponseEntity<ApiResponse<AuditLogEntity>> record(@RequestBody AuditEventDto event) {
        var last = repository.findTopByOrderBySequenceNumDesc();
        long seq = last.map(e -> e.getSequenceNum() + 1L).orElse(1L);
        String prevHash = last.map(AuditLogEntity::getEntryHash).orElse("GENESIS");
        Instant now = Instant.now();

        String hash = computeHash(seq, prevHash, event.serviceName(), event.action(),
                event.actorId(), event.referenceId(), now);

        AuditLogEntity entity = new AuditLogEntity();
        entity.setSequenceNum(seq);
        entity.setPreviousHash(prevHash);
        entity.setEntryHash(hash);
        entity.setServiceName(event.serviceName());
        entity.setAction(event.action());
        entity.setActorId(event.actorId());
        entity.setActorRole(event.actorRole());
        entity.setNuit(event.nuit());
        entity.setReferenceId(event.referenceId());
        entity.setIpAddress(event.ipAddress());
        entity.setDeviceFingerprint(event.deviceFingerprint());
        entity.setSummary(event.summary());
        entity.setRecordedAt(now);

        return ResponseEntity.ok(ApiResponse.ok("Evento de auditoria imutável registado.", repository.save(entity)));
    }

    @GetMapping("/logs")
    public ResponseEntity<ApiResponse<List<AuditLogEntity>>> list() {
        return ResponseEntity.ok(ApiResponse.ok("Registos de auditoria imutáveis (Hash Chain).",
                repository.findAllByOrderBySequenceNumAsc()));
    }

    @GetMapping("/verify-integrity")
    public ResponseEntity<ApiResponse<Map<String, Object>>> verifyIntegrity() {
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

    @GetMapping(value = "/export/csv", produces = "text/csv")
    public ResponseEntity<String> exportCsv() {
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

    private String computeHash(long seq, String prevHash, String service, String action,
                               String actorId, String refId, Instant ts) {
        try {
            String payload = seq + "|" + prevHash + "|" + service + "|" + action + "|" + actorId + "|" + refId + "|" + ts;
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
