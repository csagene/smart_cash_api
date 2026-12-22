package mz.co.bancosmart.identity;

import mz.co.bancosmart.common.dto.MrfConformanceUpdateRequest;
import mz.co.bancosmart.common.dto.MrfFixationFileDetailDto;
import mz.co.bancosmart.common.dto.ScadTokenGenerateRequest;
import mz.co.bancosmart.common.dto.ScadTokenRequest;
import mz.co.bancosmart.identity.controller.ScvdCreditCodeAndMrfController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "bancosmart.scvd.mode=mock")
class ScvdCreditCodeAndMrfTests {

    @Autowired
    private ScvdCreditCodeAndMrfController controller;

    @Test
    void shouldGenerateQueryOnceAndValidateConsumeCreditCode() {
        var generated = controller.generateCreditCode(new ScadTokenGenerateRequest(
                "credito_funcionario", "100379120", "27A001141", "258840000000", true
        ));
        assertEquals(HttpStatus.OK, generated.getStatusCode());
        String token = generated.getBody().data().token();
        assertNotNull(token);

        // 1ª consulta /query deve devolver rendimentoMensal
        var queried = controller.queryCreditCode(new ScadTokenRequest(token));
        assertEquals(HttpStatus.OK, queried.getStatusCode());
        assertTrue(queried.getBody().data().valid());
        assertEquals(new BigDecimal("52642.79"), queried.getBody().data().rendimentoMensal());

        // 2ª consulta /query deve falhar com 409 Conflict (CONSULT_ALREADY_CONSUMED)
        ResponseStatusException conflict = assertThrows(ResponseStatusException.class,
                () -> controller.queryCreditCode(new ScadTokenRequest(token)));
        assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());

        // 1ª validação /validate consome definitivamente o código
        var validated = controller.validateCreditCode(new ScadTokenRequest(token));
        assertEquals(HttpStatus.OK, validated.getStatusCode());
        assertTrue(validated.getBody().data().valid());

        // 2ª validação /validate deve falhar com 404 Not Found (TOKEN_INVALID)
        ResponseStatusException notFound = assertThrows(ResponseStatusException.class,
                () -> controller.validateCreditCode(new ScadTokenRequest(token)));
        assertEquals(HttpStatus.NOT_FOUND, notFound.getStatusCode());
    }

    @Test
    void shouldRejectQueryWhenShareMyInfoIsFalse() {
        var generated = controller.generateCreditCode(new ScadTokenGenerateRequest(
                null, "100379120", "27A001141", "258840000000", false
        ));
        String token = generated.getBody().data().token();

        ResponseStatusException forbidden = assertThrows(ResponseStatusException.class,
                () -> controller.queryCreditCode(new ScadTokenRequest(token)));
        assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatusCode());
    }

    @Test
    void shouldFetchMrfConformanceByNuitAndBankCodeAndApprove() {
        var pendingRes = controller.fetchConformanceByNuitAndBank("100379120", "527", true);
        assertEquals(HttpStatus.OK, pendingRes.getStatusCode());
        List<MrfFixationFileDetailDto> pending = pendingRes.getBody().data();
        assertFalse(pending.isEmpty());
        MrfFixationFileDetailDto first = pending.get(0);
        assertEquals("527", first.deductionTypeCode());
        assertEquals("PENDING_CONFORMANCE", first.conformanceStatusSCVD());

        MrfFixationFileDetailDto approved = new MrfFixationFileDetailDto(
                first.id(), first.employeeNuit(), first.organicCode(), first.bankReference(),
                first.bankDescripion(), first.value(), first.startDate(), first.endDate(),
                first.operation(), "APPROVED_CONFORMANCE", first.creationDate(),
                first.deductionTypeCode(), first.state(), first.active(),
                first.createdBy(), first.fixationDurationInMonths()
        );
        var updateRes = controller.updateConformance(new MrfConformanceUpdateRequest(List.of(approved)));
        assertEquals(HttpStatus.OK, updateRes.getStatusCode());

        var remaining = controller.fetchConformanceByNuitAndBank("100379120", "527", true).getBody().data();
        assertTrue(remaining.isEmpty());
    }
}
