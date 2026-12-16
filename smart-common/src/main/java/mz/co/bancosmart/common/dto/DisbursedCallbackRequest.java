package mz.co.bancosmart.common.dto;

public record DisbursedCallbackRequest(
        String disbursementId,
        String channel,
        String destinationReference
) {}
