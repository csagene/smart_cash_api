package mz.co.bancosmart.credit;

import mz.co.bancosmart.common.dto.AmlKycScreenRequest;
import mz.co.bancosmart.common.enums.DisbursementChannel;
import mz.co.bancosmart.common.enums.DocumentType;
import mz.co.bancosmart.credit.controller.ComplianceAndGedController;
import mz.co.bancosmart.credit.controller.CreditOrchestratorController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class ComplianceAndGedTests {

    @Autowired
    private ComplianceAndGedController complianceController;

    @Autowired
    private CreditOrchestratorController creditController;

    @Test
    void shouldScreenAmlKycAndBlockSanctionedNuit() {
        var approved = complianceController.screenAmlKyc("100379120", "ROLE_FAE", null,
                new AmlKycScreenRequest("100379120", "Joao Sitoe", "110100123456A",
                        new BigDecimal("250000.00"), "BS-2026-AML1"));
        assertEquals(HttpStatus.OK, approved.getStatusCode());
        assertTrue(approved.getBody().data().isCleared());

        // NUIT começado por 999 simula alerta de sanções/AML no modo mock
        var blocked = creditController.submitFixation("CRED-AML-BLOCK", "999111222", "ROLE_FAE", null,
                new CreditOrchestratorController.SubmitCreditRequest(
                        "999111222", new BigDecimal("200000.00"), 24,
                        DisbursementChannel.MPESA, "841234567", "NEW_LOAN", null
                ));
        assertEquals(HttpStatus.FORBIDDEN, blocked.getStatusCode());
    }

    @Test
    void shouldForwardDocumentToGedAndStoreOnlyMetadataAndSha256() throws Exception {
        MockMultipartFile biFile = new MockMultipartFile(
                "file", "BI_100379120.pdf", "application/pdf", "fake-bi-pdf-content".getBytes());

        var uploaded = complianceController.uploadToGed(
                "BS-2026-DOC1", "100379120", DocumentType.BI, biFile, "100379120", "ROLE_FAE", null);
        assertEquals(HttpStatus.OK, uploaded.getStatusCode());
        assertTrue(uploaded.getBody().data().getGedDocumentId().startsWith("GED-BI-"));
        assertEquals(64, uploaded.getBody().data().getSha256Checksum().length());
        assertEquals("ARCHIVED_IN_GED", uploaded.getBody().data().getGedStatus());

        var listed = complianceController.listDocumentsForApplication("BS-2026-DOC1", "ROLE_ADMIN", null);
        assertEquals(HttpStatus.OK, listed.getStatusCode());
        assertEquals(1, listed.getBody().data().size());
        assertEquals(DocumentType.BI, listed.getBody().data().get(0).getDocumentType());
    }
}
