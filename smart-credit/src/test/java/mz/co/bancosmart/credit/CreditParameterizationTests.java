package mz.co.bancosmart.credit;

import mz.co.bancosmart.credit.controller.CreditOrchestratorController;
import mz.co.bancosmart.credit.controller.CreditParameterController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class CreditParameterizationTests {

    @Autowired
    private CreditParameterController paramController;

    @Autowired
    private CreditOrchestratorController orchestratorController;

    @Test
    void shouldLoadSeededBancoSmartCatalogAndMaximumValues() {
        var catalogRes = paramController.getSimulationCatalog();
        assertEquals(HttpStatus.OK, catalogRes.getStatusCode());
        var catalog = catalogRes.getBody().data();
        assertEquals("Banco Smart", catalog.institutionName());
        assertTrue(catalog.creditTypes().size() >= 5);
        assertTrue(catalog.products().size() >= 6);

        Long consumoId = catalog.creditTypes().stream()
                .filter(t -> "CONSUMO".equals(t.getCode()))
                .findFirst().orElseThrow().getId();

        var maxRes = paramController.getMaximumValues(consumoId);
        assertEquals(HttpStatus.OK, maxRes.getStatusCode());
        assertEquals(new BigDecimal("1500000.00"), maxRes.getBody().data().maximumLoanValue());
        assertEquals(60, maxRes.getBody().data().maximumPeriodOfPayment());
    }

    @Test
    void shouldCreateCustomCreditProductAndSimulateEffortRate() {
        var types = paramController.listCreditTypes(false).getBody().data();
        Long consumoId = types.stream().filter(t -> "CONSUMO".equals(t.getCode())).findFirst().orElseThrow().getId();

        var created = paramController.createCreditProduct("ROLE_ADMIN", null,
                new CreditParameterController.CreditProductRequest(
                        "SMART_PROMO_2026",
                        "Smart Campanha FAE 2026",
                        consumoId,
                        new BigDecimal("19.50"),
                        new BigDecimal("20000.00"),
                        new BigDecimal("800000.00"),
                        6, 48,
                        new BigDecimal("1.00"),
                        new BigDecimal("0.50"),
                        new BigDecimal("0.50"),
                        new BigDecimal("500000.00"),
                        true
                ));
        assertEquals(HttpStatus.CREATED, created.getStatusCode());
        assertEquals("Banco Smart", created.getBody().data().bankName());

        var sim = orchestratorController.simulate(new CreditOrchestratorController.SimulationRequest(
                new BigDecimal("200000.00"),
                36,
                new BigDecimal("15000.00"),
                "NEW_LOAN",
                "SMART_PROMO_2026",
                consumoId,
                new BigDecimal("45000.00")
        ));
        assertEquals(HttpStatus.OK, sim.getStatusCode());
        var data = sim.getBody().data();
        assertEquals("SMART_PROMO_2026", data.productCode());
        assertEquals("Banco Smart", data.bankName());
        assertTrue(data.eligibleWithinMargin());
        assertTrue(data.withinProductLimits());
        assertTrue(data.effortRatePercent().compareTo(BigDecimal.ZERO) > 0);
        assertTrue(data.effortRatePercent().compareTo(data.maximumEffortRatePercent()) <= 0);

        var options = orchestratorController.simulateOptions(new CreditOrchestratorController.SimulationRequest(
                new BigDecimal("200000.00"),
                36,
                new BigDecimal("15000.00"),
                "NEW_LOAN",
                null,
                consumoId,
                new BigDecimal("45000.00")
        ));
        assertEquals(HttpStatus.OK, options.getStatusCode());
        assertTrue(options.getBody().data().size() >= 2);
    }
}
