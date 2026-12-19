package mz.co.bancosmart.user;

import mz.co.bancosmart.user.controller.BackofficeUserController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "bancosmart.scvd.mode=mock")
class BackofficeUserControllerTests {

    @Autowired
    private BackofficeUserController userController;

    @Test
    void shouldLoginSeededAdminAndManageBackofficeUsers() {
        var login = userController.login(new BackofficeUserController.UserLoginRequest("admin", "SmartAdmin@2026"));
        assertEquals(HttpStatus.OK, login.getStatusCode());
        assertNotNull(login.getBody().data().get("token"));
        assertEquals("ROLE_ADMIN", login.getBody().data().get("role"));

        var created = userController.createUser("admin", "ROLE_ADMIN", null,
                new BackofficeUserController.CreateUserRequest(
                        "gestor.credito", "Maria Fernanda Mabote", "maria@bancosmart.co.mz",
                        "258841112233", "ROLE_BANK_OFFICER", "Crédito FAE", "SenhaForte@2026"
                ));
        assertEquals(HttpStatus.CREATED, created.getStatusCode());
        Long userId = created.getBody().data().getId();

        var newUserLogin = userController.login(new BackofficeUserController.UserLoginRequest("maria@bancosmart.co.mz", "SenhaForte@2026"));
        assertEquals(HttpStatus.OK, newUserLogin.getStatusCode());
        assertEquals("ROLE_BANK_OFFICER", newUserLogin.getBody().data().get("role"));

        var disabled = userController.toggleStatus(userId, "admin", "ROLE_ADMIN", null,
                new BackofficeUserController.StatusRequest(false));
        assertEquals(HttpStatus.OK, disabled.getStatusCode());
        assertFalse(disabled.getBody().data().isActive());

        var blockedLogin = userController.login(new BackofficeUserController.UserLoginRequest("gestor.credito", "SenhaForte@2026"));
        assertEquals(HttpStatus.UNAUTHORIZED, blockedLogin.getStatusCode());
    }
}
