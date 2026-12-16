package mz.co.bancosmart.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record AmlKycScreenRequest(
        @NotBlank String nuit,
        String fullName,
        String biNumber,
        @NotNull BigDecimal requestedAmountMzn,
        String applicationId
) {}
