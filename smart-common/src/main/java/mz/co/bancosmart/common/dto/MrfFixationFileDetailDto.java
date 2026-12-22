package mz.co.bancosmart.common.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;

/**
 * Espelha SCVDFixationFileDetailDTO do SCVD/MRF.
 * Nota: mantém o nome exacto "bankDescripion" exigido pelo contrato JSON do SCVD/MRF.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MrfFixationFileDetailDto(
        Long id,
        String employeeNuit,
        String organicCode,
        String bankReference,
        String bankDescripion,
        BigDecimal value,
        String startDate,
        String endDate,
        String operation,
        String conformanceStatusSCVD,
        String creationDate,
        String deductionTypeCode,
        String state,
        Boolean active,
        Long createdBy,
        Integer fixationDurationInMonths
) {}
