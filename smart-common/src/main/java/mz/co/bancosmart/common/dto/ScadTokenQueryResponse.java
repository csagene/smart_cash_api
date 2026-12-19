package mz.co.bancosmart.common.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.util.List;

/**
 * Espelha SimpleTokenQueryResponseDTO devolvido pelo SCVD nos endpoints
 * /pews/scad/tokens/query e /pews/scad/tokens/validate (incluindo rendimentoMensal opcional do MEX).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ScadTokenQueryResponse(
        String token,
        boolean valid,
        String nuit,
        String organicCode,
        String scope,
        String contact,
        String bank,
        String clientId,
        String timestamp,
        String message,
        String fullName,
        String dateOfBirth,
        String email,
        String phoneNumber,
        String assignment,
        String organicDescription,
        String assignmentType,
        String assignmentStatus,
        String careerCode,
        String careerDescription,
        List<EmployeeAssignmentDto> assignments,
        BigDecimal rendimentoMensal
) {}
