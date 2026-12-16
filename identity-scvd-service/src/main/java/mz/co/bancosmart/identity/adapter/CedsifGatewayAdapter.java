package mz.co.bancosmart.identity.adapter;

import mz.co.bancosmart.common.dto.ScvdFixationDecisionRequest;
import mz.co.bancosmart.common.dto.ScvdFixationOrderDto;
import mz.co.bancosmart.common.dto.ScvdFixationSubmitRequest;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Porta de integração com o SCVD (CEDSIF, IP) — Fonte de Verdade para:
 * 1. Consulta de Funcionário Público (FAE), KYC e rendimento para simulação;
 * 2. Validação biométrica facial remota (/biometricws/biometric/validate-document);
 * 3. Gestão de Pedidos de Fixação (Submeter, Listar pedidos submetidos, Aprovar e Rejeitar no SCVD).
 */
public interface CedsifGatewayAdapter {

    PublicEmployeeResult findPublicEmployeeByNuit(String nuit);

    ScvdBiometricResult validateBiometricsWithScvd(String nuit, byte[] imageBytes, String filename);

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
