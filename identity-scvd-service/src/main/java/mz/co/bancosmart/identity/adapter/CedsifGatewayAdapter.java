package mz.co.bancosmart.identity.adapter;

import java.math.BigDecimal;

public interface CedsifGatewayAdapter {
    ScvdResult verifyFace(String nuit, String facialImageBase64, boolean livenessPassed);
    EsistafeIncomeResult fetchIncomeAndMargin(String nuit);

    record ScvdResult(boolean matched, double score, String fullName) {}
    record EsistafeIncomeResult(String employerEntity, boolean activeEmployment,
                                BigDecimal netMonthlyIncomeMzn, BigDecimal availableConsignableMarginMzn) {}
}
