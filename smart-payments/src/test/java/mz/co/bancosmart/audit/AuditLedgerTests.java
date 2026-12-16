package mz.co.bancosmart.audit;

import mz.co.bancosmart.audit.controller.AuditController;
import mz.co.bancosmart.common.dto.AuditEventDto;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class AuditLedgerTests {

    @Autowired
    private AuditController controller;

    @Test
    void shouldChainHashesAndExportCsv() {
        var e1 = controller.record("ROLE_ADMIN", null, new AuditEventDto(
                "agent-service", "AGENT_LOGIN", "AGT-042", "ROLE_SUPPORT_AGENT",
                null, "AGT-042", "192.168.1.10", "DEV-01", "Login autorizado", Instant.now()
        ));
        var e2 = controller.record("ROLE_ADMIN", null, new AuditEventDto(
                "web-approval-otp-service", "OTP_CONFIRMED", "104892371", "ROLE_FAE",
                "104892371", "BS-2026-08412", "192.168.1.25", "CHROME-MOB", "Aprovado via OTP", Instant.now()
        ));
        assertEquals(e1.getBody().data().getEntryHash(), e2.getBody().data().getPreviousHash());

        var verify = controller.verifyIntegrity("ROLE_ADMIN", null);
        assertEquals(HttpStatus.OK, verify.getStatusCode());
        assertEquals(true, verify.getBody().data().get("valid"));

        var csv = controller.exportCsv("ROLE_ADMIN", null);
        assertTrue(csv.getBody().contains("AGENT_LOGIN"));
        assertTrue(csv.getBody().contains("OTP_CONFIRMED"));
    }
}
