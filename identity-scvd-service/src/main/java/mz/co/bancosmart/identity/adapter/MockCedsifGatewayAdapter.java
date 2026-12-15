package mz.co.bancosmart.identity.adapter;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Implementação Mock offline/testes para o SCVD (activa quando bancosmart.scvd.mode=mock).
 */
@Component
@ConditionalOnProperty(name = "bancosmart.scvd.mode", havingValue = "mock")
public class MockCedsifGatewayAdapter implements CedsifGatewayAdapter {

    @Override
    public PublicEmployeeResult findPublicEmployeeByNuit(String nuit) {
        if (nuit == null || nuit.isBlank() || "000000000".equals(nuit)) {
            return new PublicEmployeeResult(false, false, nuit, "", "",
                    BigDecimal.ZERO, BigDecimal.ZERO, Map.of());
        }
        return new PublicEmployeeResult(
                true,
                true,
                nuit,
                "Carlos Alberto Matusse",
                "Ministério da Educação e Desenvolvimento Humano",
                new BigDecimal("42500.00"),
                new BigDecimal("14025.00"),
                Map.of("nuit", nuit, "source", "SCVD_MOCK")
        );
    }

    @Override
    public ScvdBiometricResult validateBiometricsWithScvd(String nuit, byte[] imageBytes, String filename) {
        if (imageBytes == null || imageBytes.length == 0) {
            return new ScvdBiometricResult(false, 0.0, "Imagem facial ausente.", Map.of());
        }
        return new ScvdBiometricResult(
                true,
                98.6,
                "Validação biométrica confirmada pelo SCVD (mock).",
                Map.of("valid", true, "nuit", nuit, "score", 98.6)
        );
    }
}
