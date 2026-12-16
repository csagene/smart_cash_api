package mz.co.bancosmart.agent;

import mz.co.bancosmart.agent.controller.SupportAgentController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class SupportAgentServiceTests {

    @Autowired
    private SupportAgentController controller;

    @Test
    void shouldRegisterLoginAndRevokeAgentWithDeviceBinding() {
        var created = controller.registerAgent("admin", "ROLE_ADMIN", null,
                new SupportAgentController.CreateAgentRequest(
                        "João Sitoe", "109887766", "Maputo", "DEV-ANDROID-01", LocalDate.now().plusDays(30)
                ));
        assertEquals(HttpStatus.OK, created.getStatusCode());
        String code = created.getBody().data().getAgentCode();

        // Wrong device must be blocked
        var wrongDev = controller.login(new SupportAgentController.AgentLoginRequest(code, "WRONG-DEV"));
        assertEquals(HttpStatus.FORBIDDEN, wrongDev.getStatusCode());

        // Authorized device gets JWT
        var okLogin = controller.login(new SupportAgentController.AgentLoginRequest(code, "DEV-ANDROID-01"));
        assertEquals(HttpStatus.OK, okLogin.getStatusCode());
        assertNotNull(okLogin.getBody().data().get("token"));

        // 1-click revoke blocks subsequent login
        controller.revoke(code, "admin", "ROLE_ADMIN", null);
        var afterRevoke = controller.login(new SupportAgentController.AgentLoginRequest(code, "DEV-ANDROID-01"));
        assertEquals(HttpStatus.FORBIDDEN, afterRevoke.getStatusCode());
    }
}
