package mz.co.bancosmart.common.dto;

public record FaeDecisionCallbackRequest(
        String decision,
        String webToken
) {}
