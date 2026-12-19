package mz.co.bancosmart.common.dto;

import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * Espelha MrfScvdDTO para envio de aprovação/rejeição de conformidade ao MRF via SCVD
 * (/pews/mrfpublicemployee/updateFixationFileDetailWithApprovedConformance).
 */
public record MrfConformanceUpdateRequest(
        @NotEmpty List<MrfFixationFileDetailDto> scvdFixationFileDetailDTOs
) {}
