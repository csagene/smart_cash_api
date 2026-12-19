package mz.co.bancosmart.common.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Pedido de geração de Código de Crédito no SCAD via SCVD (/pews/scad/tokens/generate).
 */
public record ScadTokenGenerateRequest(
        String escopo,
        @NotBlank String nuit,
        @NotBlank String organico,
        @NotBlank String numeroTelefone,
        Boolean shareMyInfo
) {
    public String resolvedEscopo() {
        return (escopo == null || escopo.isBlank()) ? "credito_funcionario" : escopo.trim();
    }

    public boolean resolvedShareMyInfo() {
        return Boolean.TRUE.equals(shareMyInfo);
    }
}
