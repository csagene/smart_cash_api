package mz.co.bancosmart.identity;

import com.fasterxml.jackson.databind.ObjectMapper;
import mz.co.bancosmart.identity.adapter.CedsifGatewayAdapter;
import mz.co.bancosmart.identity.adapter.RealScvdGatewayAdapter;
import mz.co.bancosmart.identity.config.ScvdProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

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
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Basic c2N2ZC1pbnBzOnNjdmRpbnBz"))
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
}
