package mz.co.bancosmart.common.dto;

import jakarta.validation.constraints.NotBlank;

public record ScvdFixationDecisionRequest(
        @NotBlank String decision,
        @NotBlank String nuit,
        boolean otpVerified,
        String reason
) {}
