package mz.co.bancosmart.audit.service;

import mz.co.bancosmart.audit.domain.AuditLogEntity;
import mz.co.bancosmart.audit.repository.AuditLogRepository;
import mz.co.bancosmart.common.dto.AuditEventDto;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;

@Service
public class AuditLedgerService {

    private final AuditLogRepository repository;

    public AuditLedgerService(AuditLogRepository repository) {
        this.repository = repository;
    }

    public synchronized AuditLogEntity appendEvent(AuditEventDto event) {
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

        return repository.save(entity);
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
