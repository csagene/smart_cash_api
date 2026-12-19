package mz.co.bancosmart.common.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Resposta da geração de Código de Crédito no SCAD via SCVD (/pews/scad/tokens/generate).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ScadTokenGenerateResponse(
        String token,
        String nuit,
        String message
) {}
