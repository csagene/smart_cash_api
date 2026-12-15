package mz.co.bancosmart.approval;

import mz.co.bancosmart.approval.controller.WebApprovalOtpController;
import mz.co.bancosmart.common.enums.CreditApplicationStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class WebApprovalOtpTests {

    @Autowired
    private WebApprovalOtpController controller;

    @Test
    void shouldRequireBiometricsThenOtpToApproveFixation() {
        String token = "tok-test-001";
        // Cannot request OTP before biometrics
        var denied = controller.requestOtp(token, new WebApprovalOtpController.DecisionRequest("APPROVE"));
        assertEquals(HttpStatus.FORBIDDEN, denied.getStatusCode());

        // 1. Biometrics on link
        var bioOk = controller.verifyBiometricsOnLink(token,
                new WebApprovalOtpController.WebBiometricRequest("base64face", true, "104892371"));
        assertEquals(HttpStatus.OK, bioOk.getStatusCode());

        // 2. Request OTP
        var otpSent = controller.requestOtp(token, new WebApprovalOtpController.DecisionRequest("APPROVE"));
        assertEquals(HttpStatus.OK, otpSent.getStatusCode());
        String otp = otpSent.getBody().data().get("devPreviewOtp");

        // 3. Confirm OTP
        var confirmed = controller.confirmOtp(token, new WebApprovalOtpController.ConfirmOtpRequest(otp));
        assertEquals(HttpStatus.OK, confirmed.getStatusCode());
        assertEquals(CreditApplicationStatus.APPROVED_BY_FAE, confirmed.getBody().data().get("finalStatus"));
    }
}
