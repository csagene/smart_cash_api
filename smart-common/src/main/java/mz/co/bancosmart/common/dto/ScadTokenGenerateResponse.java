package mz.co.bancosmart.common.dto;

/**
 * Resposta da geração de Código de Crédito no SCAD via SCVD (/pews/scad/tokens/generate).
 */
public record ScadTokenGenerateResponse(
        String token,
        String nuit,
        String message
) {}
