package mz.co.bancosmart.credit;

import mz.co.bancosmart.common.enums.DisbursementChannel;
import mz.co.bancosmart.credit.controller.CreditOrchestratorController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class CreditOrchestratorTests {

    @Autowired
    private CreditOrchestratorController controller;

    @Test
    void shouldSimulateAndSubmitCreditWithPhysicalGuaranteeFlag() {
        var sim = controller.simulate(new CreditOrchestratorController.SimulationRequest(
                new BigDecimal("250000.00"), 36, new BigDecimal("14025.00"), "NEW_LOAN"
        ));
        assertEquals(HttpStatus.OK, sim.getStatusCode());
        assertTrue(sim.getBody().data().eligibleWithinMargin());
        assertFalse(sim.getBody().data().requiresPhysicalGuarantee());

        var highLoan = controller.submitFixation("CRED-IDEMP-99", "AGT-001", "ROLE_SUPPORT_AGENT", null,
                new CreditOrchestratorController.SubmitCreditRequest(
                        "104892371", new BigDecimal("900000.00"), 48,
                        DisbursementChannel.CONTA_BANCO_SMART, "000100001234567890123", "TOP_UP", "AGT-001"
                ));
        assertEquals(HttpStatus.OK, highLoan.getStatusCode());
        assertTrue(highLoan.getBody().data().isRequiresPhysicalGuarantee());
        assertNotNull(highLoan.getBody().data().getWebApprovalToken());
    }
}
