package mz.co.bancosmart.common.dto;

/**
 * Vinculação funcional do FAE no SNGRH.
 */
public record EmployeeAssignmentDto(
        String organicCode,
        String organicDescription,
        String assignmentStatus,
        String careerCode,
        String careerDescription,
        String assignmentType
) {}
