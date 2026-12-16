package mz.co.bancosmart.identity;

import com.fasterxml.jackson.databind.ObjectMapper;
import mz.co.bancosmart.common.dto.ScvdFixationDecisionRequest;
import mz.co.bancosmart.common.dto.ScvdFixationOrderDto;
import mz.co.bancosmart.common.dto.ScvdFixationSubmitRequest;
import mz.co.bancosmart.identity.adapter.CedsifGatewayAdapter;
import mz.co.bancosmart.identity.adapter.RealScvdGatewayAdapter;
import mz.co.bancosmart.identity.config.ScvdProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class RealScvdGatewayAdapterTests {

    @Test
    void shouldAuthenticateLookupPublicEmployeeAndValidateBiometricsViaScvdEndpoints() {
        ScvdProperties props = new ScvdProperties();
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        // 1. SCVD-AUTH OAuth2 Token
        server.expect(requestTo("https://scvd-mobile-api.rsig.gov.mz/scvd/services/api/v1.0/authws/oauth/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Basic c2N2ZC1hcGk6c2N2ZGFwaQ=="))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andRespond(withSuccess("{\"access_token\":\"scvd-jwt-token-123\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));

        // 2. Trazer dados do Funcionário Público pelo NUIT
        server.expect(requestTo("https://scvd-mobile-api.rsig.gov.mz/scvd/services/api/v1.0/pews/sngrhpublicemployee/findPublicEmployeeDetailsAssignmentByNuit/100379120"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer scvd-jwt-token-123"))
                .andRespond(withSuccess("{\"fullName\":\"Joao Manuel Sitoe\",\"organicUnitName\":\"Ministerio da Saude\",\"active\":true,\"netMonthlyIncome\":45000.00}", MediaType.APPLICATION_JSON));

        // 3. Validação Biométrica Facial no SCVD (multipart/form-data com File + Document)
        server.expect(requestTo("https://scvd-mobile-api.rsig.gov.mz/scvd/services/api/v1.0/biometricws/biometric/validate-document"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer scvd-jwt-token-123"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
                .andRespond(withSuccess("{\"valid\":true,\"score\":99.1,\"message\":\"Face matched\"}", MediaType.APPLICATION_JSON));

        RealScvdGatewayAdapter adapter = new RealScvdGatewayAdapter(builder, props, new ObjectMapper());

        CedsifGatewayAdapter.PublicEmployeeResult fae = adapter.findPublicEmployeeByNuit("100379120");
        assertThat(fae.isPublicEmployee()).isTrue();
        assertThat(fae.activeEmployment()).isTrue();
        assertThat(fae.fullName()).isEqualTo("Joao Manuel Sitoe");
        assertThat(fae.employerEntity()).isEqualTo("Ministerio da Saude");

        CedsifGatewayAdapter.ScvdBiometricResult bio = adapter.validateBiometricsWithScvd(
                "100379120", "fake-jpeg-bytes".getBytes(), "selfie.jpg");
        assertThat(bio.validatedByScvd()).isTrue();
        assertThat(bio.score()).isEqualTo(99.1);

        server.verify();
    }

    @Test
    void shouldManageFixationOrdersInMockModeUntilRealScvdCurlsArrive() {
        ScvdProperties props = new ScvdProperties();
        props.setFixationMode("mock");
        RealScvdGatewayAdapter adapter = new RealScvdGatewayAdapter(RestClient.builder(), props, new ObjectMapper());

        ScvdFixationOrderDto created = adapter.submitFixationOrder(new ScvdFixationSubmitRequest(
                "100379120", new BigDecimal("250000.00"), 36, new BigDecimal("9800.00"), "BANCO_SMART", "AGT-01"
        ));
        assertThat(created.scvdOrderId()).startsWith("SCVD-FIX-");
        assertThat(created.status()).isEqualTo("PENDING_FAE_APPROVAL");

        List<ScvdFixationOrderDto> listed = adapter.listFixationOrdersByNuit("100379120");
        assertThat(listed).hasSize(1);
        assertThat(listed.get(0).scvdOrderId()).isEqualTo(created.scvdOrderId());

        ScvdFixationOrderDto approved = adapter.decideFixationOrder(
                created.scvdOrderId(),
                new ScvdFixationDecisionRequest("APPROVE", "100379120", true, "OTP confirmado")
        );
        assertThat(approved.status()).isEqualTo("APPROVED_BY_FAE");
    }

    @Test
    void shouldCallRealScvdFixationEndpointsWhenFixationModeIsReal() {
        ScvdProperties props = new ScvdProperties();
        props.setFixationMode("real");
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        server.expect(requestTo("https://scvd-mobile-api.rsig.gov.mz/scvd/services/api/v1.0/authws/oauth/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\":\"scvd-fix-token\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));

        server.expect(requestTo("https://scvd-mobile-api.rsig.gov.mz/scvd/services/api/v1.0/fixationws/fixation/submit"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer scvd-fix-token"))
                .andRespond(withSuccess("{\"orderId\":\"SCVD-REAL-001\",\"nuit\":\"100379120\",\"status\":\"PENDING_FAE_APPROVAL\"}", MediaType.APPLICATION_JSON));

        server.expect(requestTo("https://scvd-mobile-api.rsig.gov.mz/scvd/services/api/v1.0/fixationws/fixation/by-nuit/100379120"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer scvd-fix-token"))
                .andRespond(withSuccess("[{\"orderId\":\"SCVD-REAL-001\",\"nuit\":\"100379120\",\"status\":\"PENDING_FAE_APPROVAL\"}]", MediaType.APPLICATION_JSON));

        server.expect(requestTo("https://scvd-mobile-api.rsig.gov.mz/scvd/services/api/v1.0/fixationws/fixation/SCVD-REAL-001/approve"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer scvd-fix-token"))
                .andRespond(withSuccess("{\"orderId\":\"SCVD-REAL-001\",\"nuit\":\"100379120\",\"status\":\"APPROVED_BY_FAE\"}", MediaType.APPLICATION_JSON));

        RealScvdGatewayAdapter adapter = new RealScvdGatewayAdapter(builder, props, new ObjectMapper());

        ScvdFixationOrderDto created = adapter.submitFixationOrder(new ScvdFixationSubmitRequest(
                "100379120", new BigDecimal("250000.00"), 36, new BigDecimal("9800.00"), "BANCO_SMART", "AGT-01"
        ));
        assertThat(created.scvdOrderId()).isEqualTo("SCVD-REAL-001");

        List<ScvdFixationOrderDto> orders = adapter.listFixationOrdersByNuit("100379120");
        assertThat(orders).hasSize(1);

        ScvdFixationOrderDto approved = adapter.decideFixationOrder(
                "SCVD-REAL-001", new ScvdFixationDecisionRequest("APPROVE", "100379120", true, "OK"));
        assertThat(approved.status()).isEqualTo("APPROVED_BY_FAE");

        server.verify();
    }
}
