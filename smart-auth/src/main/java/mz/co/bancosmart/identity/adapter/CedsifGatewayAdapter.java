package mz.co.bancosmart.identity.adapter;

import mz.co.bancosmart.common.dto.MrfConformanceUpdateRequest;
import mz.co.bancosmart.common.dto.MrfFixationFileDetailDto;
import mz.co.bancosmart.common.dto.ScadTokenGenerateRequest;
import mz.co.bancosmart.common.dto.ScadTokenGenerateResponse;
import mz.co.bancosmart.common.dto.ScadTokenQueryResponse;
import mz.co.bancosmart.common.dto.ScvdFixationDecisionRequest;
import mz.co.bancosmart.common.dto.ScvdFixationOrderDto;
import mz.co.bancosmart.common.dto.ScvdFixationSubmitRequest;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Porta de integração com o SCVD (CEDSIF, IP) — Fonte de Verdade para:
 * 1. Consulta de Funcionário Público (FAE), vinculações (SNGRH) e rendimento mensal líquido (MEX);
 * 2. Validação biométrica facial remota (/biometricws/biometric/validate-document);
 * 3. Código de Crédito SCAD (/pews/scad/tokens/generate, /query, /validate);
 * 4. Pedidos de Fixação Pendentes e Aprovação de Conformidade no MRF.
 */
public interface CedsifGatewayAdapter {

    PublicEmployeeResult findPublicEmployeeByNuit(String nuit);

    ScvdBiometricResult validateBiometricsWithScvd(String nuit, byte[] imageBytes, String filename);

    // Código de Crédito SCAD (Guia SCVD secções 4.2, 4.3, 4.4)
    ScadTokenGenerateResponse generateCreditCode(ScadTokenGenerateRequest request);

    ScadTokenQueryResponse queryCreditCode(String token);

    ScadTokenQueryResponse validateCreditCode(String token);

    // MRF Fixação Pendente e Conformidade (por NUIT e Código do Banco)
    List<MrfFixationFileDetailDto> fetchPendingConformanceByNuit(String nuit);

    List<MrfFixationFileDetailDto> fetchConformanceByNuitAndBankCode(String nuit, String bankCode);

    Map<String, Object> updateFixationConformance(MrfConformanceUpdateRequest request);

    // Orquestração de Pedidos de Fixação
    ScvdFixationOrderDto submitFixationOrder(ScvdFixationSubmitRequest request);

    List<ScvdFixationOrderDto> listFixationOrdersByNuit(String nuit);

    ScvdFixationOrderDto decideFixationOrder(String scvdOrderId, ScvdFixationDecisionRequest request);

    record PublicEmployeeResult(
            boolean isPublicEmployee,
            boolean activeEmployment,
            String nuit,
            String fullName,
            String employerEntity,
            BigDecimal netMonthlyIncomeMzn,
            BigDecimal availableConsignableMarginMzn,
            Map<String, Object> rawScvdData
    ) {}

    record ScvdBiometricResult(
            boolean validatedByScvd,
            Double score,
            String message,
            Map<String, Object> rawScvdResponse
    ) {}
}
