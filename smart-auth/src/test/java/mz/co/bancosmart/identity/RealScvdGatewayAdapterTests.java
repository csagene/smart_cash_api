package mz.co.bancosmart.identity;

import com.fasterxml.jackson.databind.ObjectMapper;
import mz.co.bancosmart.common.dto.MrfConformanceUpdateRequest;
import mz.co.bancosmart.common.dto.MrfFixationFileDetailDto;
import mz.co.bancosmart.common.dto.ScadTokenGenerateRequest;
import mz.co.bancosmart.common.dto.ScadTokenGenerateResponse;
import mz.co.bancosmart.common.dto.ScadTokenQueryResponse;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class RealScvdGatewayAdapterTests {

    private static final String BASE = "http://172.31.4.239:8085/scvd/services/api/v1.0";

    @Test
    void shouldAuthenticateLookupPublicEmployeeWithEarningsAndValidateBiometrics() {
        ScvdProperties props = new ScvdProperties();
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        // 1. SCVD-AUTH OAuth2 Token
        server.expect(requestTo(BASE + "/authws/oauth/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Basic c2N2ZC1hcGk6c2N2ZGFwaQ=="))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andRespond(withSuccess("{\"access_token\":\"scvd-jwt-token-123\",\"expires_in\":3599}", MediaType.APPLICATION_JSON));

        // 2. Consulta FAE + Rendimento Mensal (SNGRH + MEX) conforme secção 4.5 do Guia SCVD
        server.expect(requestTo(BASE + "/pews/sngrhpublicemployee/findPublicEmployeeDetailsAssignmentWithEarningsByNuit/100379120"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer scvd-jwt-token-123"))
                .andRespond(withSuccess("""
                        {
                          "success": {
                            "content": {
                              "nuit": "100379120",
                              "fullName": "CUSTÓDIO ARMANDO MALULEQUE",
                              "assignments": [
                                {
                                  "organicCode": "27A001141",
                                  "organicDescription": "CEDSIF",
                                  "assignmentStatus": "Activo"
                                }
                              ],
                              "rendimentoMensal": 52642.79
                            }
                          }
                        }
                        """, MediaType.APPLICATION_JSON));

        // 3. Validação Biométrica Facial no SCVD
        server.expect(requestTo(BASE + "/biometricws/biometric/validate-document"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer scvd-jwt-token-123"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
                .andRespond(withSuccess("{\"valid\":true,\"score\":99.1,\"message\":\"Face matched\"}", MediaType.APPLICATION_JSON));

        RealScvdGatewayAdapter adapter = new RealScvdGatewayAdapter(builder, props, new ObjectMapper());

        CedsifGatewayAdapter.PublicEmployeeResult fae = adapter.findPublicEmployeeByNuit("100379120");
        assertThat(fae.isPublicEmployee()).isTrue();
        assertThat(fae.activeEmployment()).isTrue();
        assertThat(fae.fullName()).isEqualTo("CUSTÓDIO ARMANDO MALULEQUE");
        assertThat(fae.employerEntity()).isEqualTo("CEDSIF");
        assertThat(fae.netMonthlyIncomeMzn()).isEqualByComparingTo("52642.79");

        CedsifGatewayAdapter.ScvdBiometricResult bio = adapter.validateBiometricsWithScvd(
                "100379120", "fake-jpeg-bytes".getBytes(), "selfie.jpg");
        assertThat(bio.validatedByScvd()).isTrue();
        assertThat(bio.score()).isEqualTo(99.1);

        server.verify();
    }

    @Test
    void shouldCallRealScadCreditCodeAndMrfConformanceEndpoints() {
        ScvdProperties props = new ScvdProperties();
        props.setFixationMode("real");
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        // 1. OAuth2
        server.expect(requestTo(BASE + "/authws/oauth/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\":\"scvd-real-token\",\"expires_in\":3599}", MediaType.APPLICATION_JSON));

        // 2. SCAD Generate
        server.expect(requestTo(BASE + "/pews/scad/tokens/generate"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer scvd-real-token"))
                .andRespond(withSuccess("{\"token\":\"credsncb-EFL22V\",\"nuit\":\"100379120\",\"message\":\"Sent via SMS\"}", MediaType.APPLICATION_JSON));

        // 3. SCAD Query
        server.expect(requestTo(BASE + "/pews/scad/tokens/query"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer scvd-real-token"))
                .andRespond(withSuccess("{\"token\":\"credsncb-EFL22V\",\"valid\":true,\"nuit\":\"100379120\",\"fullName\":\"CUSTÓDIO\",\"rendimentoMensal\":52642.79}", MediaType.APPLICATION_JSON));

        // 4. SCAD Validate
        server.expect(requestTo(BASE + "/pews/scad/tokens/validate"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer scvd-real-token"))
                .andRespond(withSuccess("{\"token\":\"credsncb-EFL22V\",\"valid\":true,\"nuit\":\"100379120\",\"rendimentoMensal\":52642.79}", MediaType.APPLICATION_JSON));

        // 5. MRF Conformance by NUIT + BankCode (527)
        server.expect(requestTo(BASE + "/pews/mrfpublicemployee/fetchFixationFileDetailConformanceByNuitAndBankCode/100379120/527"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer scvd-real-token"))
                .andRespond(withSuccess("""
                        [
                          {
                            "id": 37142469,
                            "employeeNuit": "100379120",
                            "organicCode": "27A001141",
                            "bankReference": "MCR100379120CR181226001",
                            "bankDescripion": "Kuyakana",
                            "value": 771.00,
                            "operation": "C",
                            "conformanceStatusSCVD": "PENDING_CONFORMANCE",
                            "deductionTypeCode": "527",
                            "fixationDurationInMonths": 11
                          }
                        ]
                        """, MediaType.APPLICATION_JSON));

        // 6. MRF Approve Conformance
        server.expect(requestTo(BASE + "/pews/mrfpublicemployee/updateFixationFileDetailWithApprovedConformance"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer scvd-real-token"))
                .andRespond(withSuccess("{\"status\":\"OK\"}", MediaType.APPLICATION_JSON));

        RealScvdGatewayAdapter adapter = new RealScvdGatewayAdapter(builder, props, new ObjectMapper());

        ScadTokenGenerateResponse gen = adapter.generateCreditCode(new ScadTokenGenerateRequest(
                "credito_funcionario", "100379120", "27A001141", "258840000000", true));
        assertThat(gen.token()).isEqualTo("credsncb-EFL22V");

        ScadTokenQueryResponse query = adapter.queryCreditCode("credsncb-EFL22V");
        assertThat(query.rendimentoMensal()).isEqualByComparingTo("52642.79");

        ScadTokenQueryResponse validated = adapter.validateCreditCode("credsncb-EFL22V");
        assertThat(validated.valid()).isTrue();

        List<MrfFixationFileDetailDto> pending = adapter.fetchConformanceByNuitAndBankCode("100379120", "527");
        assertThat(pending).hasSize(1);
        assertThat(pending.get(0).id()).isEqualTo(37142469L);
        assertThat(pending.get(0).bankReference()).isEqualTo("MCR100379120CR181226001");

        Map<String, Object> mrfRes = adapter.updateFixationConformance(new MrfConformanceUpdateRequest(pending));
        assertThat(mrfRes).containsEntry("status", "OK");

        server.verify();
    }

    @Test
    void shouldManageFixationOrdersInMockMode() {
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

        ScvdFixationOrderDto approved = adapter.decideFixationOrder(
                created.scvdOrderId(),
                new ScvdFixationDecisionRequest("APPROVE", "100379120", true, "OTP confirmado")
        );
        assertThat(approved.status()).isEqualTo("APPROVED_BY_FAE");
    }
}
