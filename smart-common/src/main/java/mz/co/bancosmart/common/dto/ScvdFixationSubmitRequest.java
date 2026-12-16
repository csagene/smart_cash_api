package mz.co.bancosmart.common.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record ScvdFixationSubmitRequest(
        @NotBlank String nuit,
        @NotNull BigDecimal requestedAmountMzn,
        @Min(6) int termMonths,
        @NotNull BigDecimal monthlyInstallmentMzn,
        String bankCode,
        String agentCode
) {}
