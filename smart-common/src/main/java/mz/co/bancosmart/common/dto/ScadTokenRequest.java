package mz.co.bancosmart.common.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Payload de consulta (/pews/scad/tokens/query) e validação/consumo (/pews/scad/tokens/validate).
 */
public record ScadTokenRequest(
        @NotBlank String token
) {}
