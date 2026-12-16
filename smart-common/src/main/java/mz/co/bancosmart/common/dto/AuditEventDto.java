package mz.co.bancosmart.common.dto;

import java.time.Instant;

public record AuditEventDto(
        String serviceName,
        String action,
        String actorId,
        String actorRole,
        String nuit,
        String referenceId,
        String ipAddress,
        String deviceFingerprint,
        String summary,
        Instant occurredAt
) {}
