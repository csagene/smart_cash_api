package mz.co.bancosmart.common.dto;

import java.math.BigDecimal;

public record CreateApprovalSessionRequest(
        String webToken,
        String applicationId,
        String faeNuit,
        BigDecimal requestedAmountMzn,
        int termMonths,
        BigDecimal monthlyInstallmentMzn,
        String disbursementChannel,
        String destinationReference
) {}
