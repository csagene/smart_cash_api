package mz.co.bancosmart.identity.adapter;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import mz.co.bancosmart.common.dto.MrfConformanceUpdateRequest;
import mz.co.bancosmart.common.dto.MrfFixationFileDetailDto;
import mz.co.bancosmart.common.dto.ScadTokenGenerateRequest;
import mz.co.bancosmart.common.dto.ScadTokenGenerateResponse;
import mz.co.bancosmart.common.dto.ScadTokenQueryResponse;
import mz.co.bancosmart.common.dto.ScadTokenRequest;
import mz.co.bancosmart.common.dto.ScvdFixationDecisionRequest;
import mz.co.bancosmart.common.dto.ScvdFixationOrderDto;
import mz.co.bancosmart.common.dto.ScvdFixationSubmitRequest;
import mz.co.bancosmart.identity.config.ScvdProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Adaptador oficial HTTP/OAuth2 para o SCVD (CEDSIF, IP) conforme Guia Técnico de Integração SCVD:
 * 1. POST /authws/oauth/token (OAuth2 password grant + cache + renovação automática em 401)
 * 2. POST /pews/scad/tokens/generate
 * 3. POST /pews/scad/tokens/query
 * 4. POST /pews/scad/tokens/validate
 * 5. GET  /pews/sngrhpublicemployee/findPublicEmployeeDetailsAssignmentWithEarningsByNuit/{nuit}
 * 6. GET  /pews/mrfpublicemployee/fetchFixationFileDetailPendingConformanceByNuit/{nuit}
 * 7. POST /pews/mrfpublicemployee/updateFixationFileDetailWithApprovedConformance
 * 8. POST /biometricws/biometric/validate-document
 */
@Component
@ConditionalOnProperty(name = "bancosmart.scvd.mode", havingValue = "real", matchIfMissing = true)
public class RealScvdGatewayAdapter implements CedsifGatewayAdapter {

    private static final Logger log = LoggerFactory.getLogger(RealScvdGatewayAdapter.class);

    private final RestClient restClient;
    private final ScvdProperties props;
    private final ObjectMapper objectMapper;
    private final InMemoryScvdFixationStore mockFixationStore = new InMemoryScvdFixationStore();

    private volatile String cachedAccessToken;
    private volatile Instant tokenExpiresAt = Instant.EPOCH;

    public RealScvdGatewayAdapter(RestClient.Builder restClientBuilder,
                                  ScvdProperties props,
                                  ObjectMapper objectMapper) {
        this.restClient = restClientBuilder.baseUrl(props.getBaseUrl()).build();
        this.props = props;
        this.objectMapper = objectMapper;
    }

    @org.springframework.context.annotation.Configuration
    static class ScvdHttpTimeoutConfig {
        @org.springframework.context.annotation.Bean
        org.springframework.boot.web.client.RestClientCustomizer scvdTimeoutCustomizer(ScvdProperties props) {
            return builder -> {
                SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
                factory.setConnectTimeout(Duration.ofSeconds(props.getConnectTimeoutSeconds()));
                factory.setReadTimeout(Duration.ofSeconds(props.getReadTimeoutSeconds()));
                builder.requestFactory(factory);
            };
        }
    }

    /**
     * Obtém (ou reutiliza em cache) o Bearer Token OAuth2 do SCVD-AUTH.
     */
    public synchronized String getAccessToken() {
        if (cachedAccessToken != null && Instant.now().isBefore(tokenExpiresAt.minusSeconds(60))) {
            return cachedAccessToken;
        }

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "password");
        form.add("username", props.getUsername());
        form.add("password", props.getPassword());

        JsonNode tokenJson = restClient.post()
                .uri(props.getAuthPath())
                .header(HttpHeaders.AUTHORIZATION, "Basic " + props.getBasicAuth())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(JsonNode.class);

        if (tokenJson == null || !tokenJson.hasNonNull("access_token")) {
            throw new IllegalStateException("SCVD-AUTH não retornou access_token.");
        }

        this.cachedAccessToken = tokenJson.get("access_token").asText();
        long expiresIn = tokenJson.hasNonNull("expires_in") ? tokenJson.get("expires_in").asLong(1800) : 1800;
        this.tokenExpiresAt = Instant.now().plusSeconds(expiresIn);
        log.info("Token OAuth2 SCVD obtido com sucesso (expira em {}s).", expiresIn);
        return cachedAccessToken;
    }

    private synchronized void invalidateToken() {
        this.cachedAccessToken = null;
        this.tokenExpiresAt = Instant.EPOCH;
    }

    /**
     * Executa uma chamada autenticada com renovação automática do token OAuth2 caso receba HTTP 401.
     */
    private <T> T executeWithAutoRefresh(Function<String, T> call) {
        String bearer = getAccessToken();
        try {
            return call.apply(bearer);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 401) {
                log.warn("SCVD retornou 401 Unauthorized; a renovar token OAuth2 automaticamente...");
                invalidateToken();
                String refreshed = getAccessToken();
                return call.apply(refreshed);
            }
            throw ex;
        }
    }

    // ==================== 5. CONSULTA FAE + RENDIMENTO (SNGRH + MEX) ====================

    @Override
    @CircuitBreaker(name = "scvd")
    @Retry(name = "scvd")
    public PublicEmployeeResult findPublicEmployeeByNuit(String nuit) {
        try {
            JsonNode response = executeWithAutoRefresh(bearer -> restClient.get()
                    .uri(props.getPublicEmployeePath(), nuit)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(JsonNode.class));

            if (response == null || response.isEmpty()) {
                return new PublicEmployeeResult(false, false, nuit, "", "",
                        BigDecimal.ZERO, BigDecimal.ZERO, Collections.emptyMap());
            }

            // Suporta o envelope oficial { "success": { "content": { ... } } } e formato legado { "data": { ... } }
            JsonNode data = unwrapEmployeeContent(response);

            String fullName = firstText(data, "fullName", "name", "employeeName", "nome", "nomeCompleto");
            String employer = extractEmployer(data);
            boolean active = parseActiveFlag(data);

            // rendimentoMensal (MEX) é opcional caso o FAE não tenha recibo recente
            BigDecimal netIncome = firstDecimal(data,
                    "rendimentoMensal", "netMonthlyIncome", "netIncome", "rendimentoLiquido", "salarioLiquido");
            BigDecimal margin = firstDecimal(data,
                    "availableConsignableMargin", "consignableMargin", "margemConsignavel");
            if (margin.compareTo(BigDecimal.ZERO) == 0 && netIncome.compareTo(BigDecimal.ZERO) > 0) {
                margin = netIncome.multiply(new BigDecimal("0.33")).setScale(2, RoundingMode.HALF_UP);
            }

            Map<String, Object> raw = toMap(response);
            boolean found = !fullName.isBlank() || (data.hasNonNull("nuit") && !data.get("nuit").asText().isBlank());

            return new PublicEmployeeResult(found, active, nuit, fullName, employer, netIncome, margin, raw);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 404) {
                log.warn("NUIT {} não encontrado no SCVD como Funcionário Público.", nuit);
                return new PublicEmployeeResult(false, false, nuit, "", "",
                        BigDecimal.ZERO, BigDecimal.ZERO, Collections.emptyMap());
            }
            throw ex;
        }
    }

    // ==================== 2, 3, 4. CÓDIGO DE CRÉDITO SCAD ====================

    @Override
    @CircuitBreaker(name = "scvd")
    @Retry(name = "scvd")
    public ScadTokenGenerateResponse generateCreditCode(ScadTokenGenerateRequest request) {
        Map<String, Object> payload = Map.of(
                "escopo", request.resolvedEscopo(),
                "nuit", request.nuit(),
                "organico", request.organico(),
                "numeroTelefone", request.numeroTelefone(),
                "shareMyInfo", request.resolvedShareMyInfo()
        );
        return executeWithAutoRefresh(bearer -> restClient.post()
                .uri(props.getScadGeneratePath())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(ScadTokenGenerateResponse.class));
    }

    @Override
    @CircuitBreaker(name = "scvd")
    public ScadTokenQueryResponse queryCreditCode(String token) {
        return executeWithAutoRefresh(bearer -> restClient.post()
                .uri(props.getScadQueryPath())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(new ScadTokenRequest(token))
                .retrieve()
                .body(ScadTokenQueryResponse.class));
    }

    @Override
    @CircuitBreaker(name = "scvd")
    public ScadTokenQueryResponse validateCreditCode(String token) {
        return executeWithAutoRefresh(bearer -> restClient.post()
                .uri(props.getScadValidatePath())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(new ScadTokenRequest(token))
                .retrieve()
                .body(ScadTokenQueryResponse.class));
    }

    // ==================== 6 & 7. MRF FIXAÇÃO PENDENTE & CONFORMIDADE ====================

    @Override
    @CircuitBreaker(name = "scvd")
    @Retry(name = "scvd")
    public List<MrfFixationFileDetailDto> fetchPendingConformanceByNuit(String nuit) {
        return fetchConformanceByNuitAndBankCode(nuit, props.getBankCode());
    }

    @Override
    @CircuitBreaker(name = "scvd")
    @Retry(name = "scvd")
    public List<MrfFixationFileDetailDto> fetchConformanceByNuitAndBankCode(String nuit, String bankCode) {
        String resolvedBankCode = (bankCode == null || bankCode.isBlank()) ? props.getBankCode() : bankCode.trim();
        JsonNode response = executeWithAutoRefresh(bearer -> restClient.get()
                .uri(props.getMrfPendingConformancePath(), nuit, resolvedBankCode)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(JsonNode.class));

        if (response == null || response.isNull()) {
            return List.of();
        }
        JsonNode arrayNode = response.isArray() ? response
                : (response.has("data") && response.get("data").isArray() ? response.get("data") : null);
        if (arrayNode == null) {
            return List.of();
        }
        return objectMapper.convertValue(arrayNode, new TypeReference<>() {});
    }

    @Override
    @CircuitBreaker(name = "scvd")
    public Map<String, Object> updateFixationConformance(MrfConformanceUpdateRequest request) {
        JsonNode response = executeWithAutoRefresh(bearer -> restClient.post()
                .uri(props.getMrfApproveConformancePath())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(JsonNode.class));

        if (response == null || response.isNull()) {
            return Map.of("status", "UPDATED");
        }
        if (response.isObject()) {
            return toMap(response);
        }
        return Map.of("message", response.asText());
    }

    // ==================== 8. VALIDAÇÃO BIOMÉTRICA FACIAL ====================

    @Override
    @CircuitBreaker(name = "scvd")
    @Retry(name = "scvd")
    public ScvdBiometricResult validateBiometricsWithScvd(String nuit, byte[] imageBytes, String filename) {
        String safeFilename = (filename == null || filename.isBlank()) ? "selfie.jpg" : filename;
        String documentJson = "{\"code\":\"" + nuit + "\",\"type\":{\"code\":\"NUIT\"}}";

        ByteArrayResource fileResource = new ByteArrayResource(imageBytes) {
            @Override
            public String getFilename() {
                return safeFilename;
            }
        };

        HttpHeaders fileHeaders = new HttpHeaders();
        fileHeaders.setContentType(MediaType.IMAGE_JPEG);

        HttpHeaders docHeaders = new HttpHeaders();
        docHeaders.setContentType(MediaType.APPLICATION_JSON);

        MultiValueMap<String, Object> multipartBody = new LinkedMultiValueMap<>();
        multipartBody.add("File", new HttpEntity<>(fileResource, fileHeaders));
        multipartBody.add("Document", new HttpEntity<>(documentJson, docHeaders));

        try {
            JsonNode response = executeWithAutoRefresh(bearer -> restClient.post()
                    .uri(props.getBiometricValidatePath())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(multipartBody)
                    .retrieve()
                    .body(JsonNode.class));

            Map<String, Object> raw = toMap(response);
            boolean validated = parseBiometricValid(response);
            Double score = parseBiometricScore(response);
            String msg = firstText(response, "message", "status", "description");
            if (msg.isBlank()) {
                msg = validated ? "Validação biométrica confirmada pelo SCVD." : "Validação biométrica rejeitada pelo SCVD.";
            }

            return new ScvdBiometricResult(validated, score, msg, raw);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().is4xxClientError()) {
                log.warn("SCVD rejeitou validação biométrica para NUIT {}: HTTP {}", nuit, ex.getStatusCode().value());
                return new ScvdBiometricResult(false, null,
                        "Validação biométrica rejeitada pelo SCVD (HTTP " + ex.getStatusCode().value() + ").",
                        Collections.emptyMap());
            }
            throw ex;
        }
    }

    // ==================== ORQUESTRAÇÃO DE PEDIDOS DE FIXAÇÃO ====================

    @Override
    @CircuitBreaker(name = "scvd")
    @Retry(name = "scvd")
    public ScvdFixationOrderDto submitFixationOrder(ScvdFixationSubmitRequest request) {
        // Mantém fallback local para submissão caso o banco submeta via ficheiro MRF / batch
        return mockFixationStore.submit(request);
    }

    @Override
    @CircuitBreaker(name = "scvd")
    @Retry(name = "scvd")
    public List<ScvdFixationOrderDto> listFixationOrdersByNuit(String nuit) {
        if (!"mrf".equalsIgnoreCase(props.getFixationMode()) || !props.isMrfEnabled()) {
            return mockFixationStore.listByNuit(nuit);
        }
        List<MrfFixationFileDetailDto> pending = fetchPendingConformanceByNuit(nuit);
        List<ScvdFixationOrderDto> mapped = new ArrayList<>();
        for (MrfFixationFileDetailDto d : pending) {
            int months = d.fixationDurationInMonths() != null ? d.fixationDurationInMonths() : 12;
            BigDecimal installment = d.value() != null ? d.value() : BigDecimal.ZERO;
            mapped.add(new ScvdFixationOrderDto(
                    d.bankReference() != null ? d.bankReference() : "MRF-" + nuit,
                    d.employeeNuit() != null ? d.employeeNuit() : nuit,
                    d.bankDescripion() != null ? d.bankDescripion() : "Banco Smart",
                    installment.multiply(BigDecimal.valueOf(months)),
                    months,
                    installment,
                    d.conformanceStatusSCVD() != null ? d.conformanceStatusSCVD() : "PENDING_CONFORMANCE",
                    Instant.now(),
                    objectMapper.convertValue(d, new TypeReference<>() {})
            ));
        }
        return mapped;
    }

    @Override
    @CircuitBreaker(name = "scvd")
    public ScvdFixationOrderDto decideFixationOrder(String scvdOrderId, ScvdFixationDecisionRequest request) {
        if (!"mrf".equalsIgnoreCase(props.getFixationMode()) || !props.isMrfEnabled()) {
            return mockFixationStore.decide(scvdOrderId, request);
        }
        boolean isApprove = "APPROVE".equalsIgnoreCase(request.decision());
        String conformanceStatus = isApprove ? "APPROVED_CONFORMANCE" : "REJECTED_CONFORMANCE";

        List<MrfFixationFileDetailDto> pending = fetchPendingConformanceByNuit(request.nuit());
        MrfFixationFileDetailDto target = pending.stream()
                .filter(p -> scvdOrderId.equalsIgnoreCase(p.bankReference()))
                .findFirst()
                .orElse(pending.isEmpty() ? null : pending.get(0));

        MrfFixationFileDetailDto updatedDetail = target != null
                ? new MrfFixationFileDetailDto(
                        target.id(), target.employeeNuit(), target.organicCode(), target.bankReference(),
                        target.bankDescripion(), target.value(), target.startDate(), target.endDate(),
                        target.operation(), conformanceStatus, target.creationDate(),
                        target.deductionTypeCode(), target.state(), target.active(),
                        target.createdBy(), target.fixationDurationInMonths())
                : new MrfFixationFileDetailDto(
                        null, request.nuit(), null, scvdOrderId, "Banco Smart",
                        BigDecimal.ZERO, null, null, "C", conformanceStatus,
                        Instant.now().toString(), props.getBankCode(), "ACTIVO", true, 1L, 12);

        Map<String, Object> mrfRes = updateFixationConformance(
                new MrfConformanceUpdateRequest(List.of(updatedDetail)));

        return new ScvdFixationOrderDto(
                updatedDetail.bankReference(),
                updatedDetail.employeeNuit(),
                updatedDetail.bankDescripion() != null ? updatedDetail.bankDescripion() : "Banco Smart",
                updatedDetail.value(),
                updatedDetail.fixationDurationInMonths() != null ? updatedDetail.fixationDurationInMonths() : 12,
                updatedDetail.value(),
                conformanceStatus,
                Instant.now(),
                mrfRes
        );
    }

    // ==================== HELPERS DE PARSING ====================

    private JsonNode unwrapEmployeeContent(JsonNode response) {
        if (response.has("success") && response.get("success").isObject()
                && response.get("success").has("content") && response.get("success").get("content").isObject()) {
            return response.get("success").get("content");
        }
        if (response.has("data") && response.get("data").isObject()) {
            return response.get("data");
        }
        return response;
    }

    private String extractEmployer(JsonNode data) {
        String employer = firstText(data, "organicDescription", "organicUnitName", "organicUnit",
                "employerEntity", "institution", "ministry", "entidadeEmpregadora", "orgao");
        if (employer.isBlank() && data.has("assignments") && data.get("assignments").isArray()
                && !data.get("assignments").isEmpty()) {
            JsonNode first = data.get("assignments").get(0);
            employer = firstText(first, "organicDescription", "organicUnitName", "organicCode");
        }
        if (employer.isBlank() && data.has("assignment") && data.get("assignment").isObject()) {
            employer = firstText(data.get("assignment"), "organicDescription", "organicUnitName", "organicUnit", "name");
        }
        return employer;
    }

    private String firstText(JsonNode node, String... fields) {
        if (node == null || !node.isObject()) return "";
        for (String f : fields) {
            if (node.hasNonNull(f) && !node.get(f).asText().isBlank()) {
                return node.get(f).asText();
            }
        }
        return "";
    }

    private BigDecimal firstDecimal(JsonNode node, String... fields) {
        if (node == null || !node.isObject()) return BigDecimal.ZERO;
        for (String f : fields) {
            if (node.hasNonNull(f)) {
                try {
                    return new BigDecimal(node.get(f).asText());
                } catch (NumberFormatException ignored) {}
            }
        }
        return BigDecimal.ZERO;
    }

    private boolean parseActiveFlag(JsonNode node) {
        if (node == null) return false;
        if (node.hasNonNull("active")) return node.get("active").asBoolean(true);
        if (node.hasNonNull("activeEmployment")) return node.get("activeEmployment").asBoolean(true);
        if (node.has("assignments") && node.get("assignments").isArray() && !node.get("assignments").isEmpty()) {
            String assignStatus = firstText(node.get("assignments").get(0), "assignmentStatus", "status");
            if (!assignStatus.isBlank()) {
                String upper = assignStatus.toUpperCase();
                return !upper.contains("INACT") && !upper.contains("SUSP") && !upper.contains("CANCEL");
            }
        }
        String status = firstText(node, "status", "state", "situacao");
        if (!status.isBlank()) {
            String upper = status.toUpperCase();
            return !upper.contains("INACT") && !upper.contains("SUSP") && !upper.contains("CANCEL");
        }
        return true;
    }

    private boolean parseBiometricValid(JsonNode node) {
        if (node == null || node.isNull()) return false;
        if (node.isBoolean()) return node.asBoolean();
        if (node.isTextual()) {
            String upper = node.asText().trim().toUpperCase();
            return upper.equals("VALID") || upper.equals("MATCHED") || upper.equals("OK")
                    || upper.equals("SUCCESS") || upper.equals("APPROVED") || upper.equals("TRUE");
        }
        for (String flag : new String[]{"valid", "matched", "verified", "success", "biometricValid"}) {
            if (node.hasNonNull(flag)) {
                return node.get(flag).asBoolean();
            }
        }
        String status = firstText(node, "status", "result");
        if (!status.isBlank()) {
            String upper = status.toUpperCase();
            return upper.equals("VALID") || upper.equals("MATCHED") || upper.equals("OK")
                    || upper.equals("SUCCESS") || upper.equals("APPROVED");
        }
        return true;
    }

    private Double parseBiometricScore(JsonNode node) {
        if (node == null) return null;
        for (String f : new String[]{"score", "confidence", "similarity", "matchScore"}) {
            if (node.hasNonNull(f) && node.get(f).isNumber()) {
                return node.get(f).asDouble();
            }
        }
        return null;
    }

    private Map<String, Object> toMap(JsonNode node) {
        if (node == null || node.isNull()) return Collections.emptyMap();
        if (!node.isObject()) return Map.of("result", node.asText());
        return objectMapper.convertValue(node, new TypeReference<>() {});
    }
}
