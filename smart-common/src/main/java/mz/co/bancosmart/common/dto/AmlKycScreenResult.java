package mz.co.bancosmart.common.dto;

import java.time.Instant;

public record AmlKycScreenResult(
        String amlReferenceId,
        String nuit,
        String status,
        String riskLevel,
        boolean pepFlag,
        boolean sanctionsMatch,
        String notes,
        Instant screenedAt
) {
    public boolean isCleared() {
        return "APPROVED".equalsIgnoreCase(status) || "CLEARED".equalsIgnoreCase(status);
    }
}
