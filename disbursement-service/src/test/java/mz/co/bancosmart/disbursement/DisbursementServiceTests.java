package mz.co.bancosmart.disbursement;

import mz.co.bancosmart.common.enums.DisbursementChannel;
import mz.co.bancosmart.disbursement.controller.DisbursementController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class DisbursementServiceTests {

    @Autowired
    private DisbursementController controller;

    @Test
    void shouldBlockThirdPartyAccountAndEnforceIdempotency() {
        var blocked = controller.disburse("IDEMP-001", "admin", "ROLE_ADMIN", null,
                new DisbursementController.DisbursementRequest(
                        "BS-2026-01", "104892371", "999999999", new BigDecimal("250000.00"),
                        DisbursementChannel.MPESA, "841234567"
                ));
        assertEquals(HttpStatus.FORBIDDEN, blocked.getStatusCode());

        var first = controller.disburse("IDEMP-002", "admin", "ROLE_ADMIN", null,
                new DisbursementController.DisbursementRequest(
                        "BS-2026-01", "104892371", "104892371", new BigDecimal("250000.00"),
                        DisbursementChannel.NIB_INTERBANCARIO, "000100001234567890123"
                ));
        var second = controller.disburse("IDEMP-002", "admin", "ROLE_ADMIN", null,
                new DisbursementController.DisbursementRequest(
                        "BS-2026-01", "104892371", "104892371", new BigDecimal("250000.00"),
                        DisbursementChannel.NIB_INTERBANCARIO, "000100001234567890123"
                ));
        assertEquals(HttpStatus.OK, first.getStatusCode());
        assertEquals(first.getBody().data().getDisbursementId(), second.getBody().data().getDisbursementId());
    }
}
