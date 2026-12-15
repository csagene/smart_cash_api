package mz.co.bancosmart.identity.adapter;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Porta de integração com o SCVD (CEDSIF, IP).
 * A validação facial é delegada integralmente ao SCVD (/biometricws/biometric/validate-document)
 * e a verificação de vínculo de Funcionário Público ao endpoint SNGRH (/pews/sngrhpublicemployee/...).
 */
public interface CedsifGatewayAdapter {

    /**
     * Passo 1: Consulta o SCVD pelo NUIT para confirmar se o cidadão é Funcionário Público (FAE)
     * e obter os dados da sua afectação.
     */
    PublicEmployeeResult findPublicEmployeeByNuit(String nuit);

    /**
     * Passo 2: Envia a foto capturada + NUIT (multipart/form-data) ao SCVD
     * para validação biométrica facial remota.
     */
    ScvdBiometricResult validateBiometricsWithScvd(String nuit, byte[] imageBytes, String filename);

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
