package mz.co.bancosmart.common.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

public record ScvdFixationOrderDto(
        String scvdOrderId,
        String nuit,
        String institutionName,
        BigDecimal requestedAmountMzn,
        int termMonths,
        BigDecimal monthlyInstallmentMzn,
        String status,
        Instant createdAt,
        Map<String, Object> rawScvdData
) {}
