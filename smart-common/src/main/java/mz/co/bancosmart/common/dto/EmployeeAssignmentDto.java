package mz.co.bancosmart.common.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Vinculação funcional do FAE no SNGRH.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EmployeeAssignmentDto(
        String organicCode,
        String organicDescription,
        String assignmentStatus,
        String careerCode,
        String careerDescription,
        String assignmentType
) {}
