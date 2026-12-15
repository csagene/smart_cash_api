package mz.co.bancosmart.identity.adapter;

import org.springframework.stereotype.Component;
import java.math.BigDecimal;

/**
 * Implementação Mock de desenvolvimento para CEDSIF (SCVD + e-SISTAFE).
 * Em homologação/produção, substitui-se pelo adapter mTLS/OAuth2 oficial do CEDSIF.
 */
@Component
public class MockCedsifGatewayAdapter implements CedsifGatewayAdapter {

    @Override
    public ScvdResult verifyFace(String nuit, String facialImageBase64, boolean livenessPassed) {
        if (!livenessPassed) {
            return new ScvdResult(false, 0.0, "");
        }
        return new ScvdResult(true, 98.6, "Carlos Alberto Matusse");
    }

    @Override
    public EsistafeIncomeResult fetchIncomeAndMargin(String nuit) {
        return new EsistafeIncomeResult(
                "Ministério da Educação e Desenvolvimento Humano",
                true,
                new BigDecimal("42500.00"),
                new BigDecimal("14025.00")
        );
    }
}
