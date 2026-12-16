package mz.co.bancosmart.identity.adapter;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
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
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Adaptador oficial HTTP/OAuth2 para o SCVD (CEDSIF, IP):
 * - Endpoints já confirmados (mode=real):
 *   1. POST /authws/oauth/token (OAuth2 password grant + Basic Auth, com cache de token)
 *   2. GET  /pews/sngrhpublicemployee/findPublicEmployeeDetailsAssignmentByNuit/{nuit}
 *   3. POST /biometricws/biometric/validate-document (multipart/form-data: File + Document JSON)
 * - Endpoints de Pedidos de Fixação (fixationMode=mock por defeito até recebermos os curls oficiais;
 *   ao mudar para fixationMode=real, chama directamente os caminhos configurados em ScvdProperties).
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
        org.springframework.boot.web.client.RestClientCustomizer scvdTimeoutCustomizer() {
            return builder -> {
                SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
                factory.setConnectTimeout(java.time.Duration.ofSeconds(10));
                factory.setReadTimeout(java.time.Duration.ofSeconds(30));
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

    @Override
    @CircuitBreaker(name = "scvd")
    @Retry(name = "scvd")
    public PublicEmployeeResult findPublicEmployeeByNuit(String nuit) {
        String bearer = getAccessToken();
        try {
            JsonNode response = restClient.get()
                    .uri(props.getPublicEmployeePath(), nuit)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(JsonNode.class);

            if (response == null || response.isEmpty()) {
                return new PublicEmployeeResult(false, false, nuit, "", "",
                        BigDecimal.ZERO, BigDecimal.ZERO, Collections.emptyMap());
            }

            JsonNode data = response.has("data") && response.get("data").isObject()
                    ? response.get("data")
                    : response;

            String fullName = firstText(data, "fullName", "name", "employeeName", "nome", "nomeCompleto");
            String employer = firstText(data, "organicUnitName", "organicUnit", "employerEntity",
                    "institution", "ministry", "entidadeEmpregadora", "orgao");
            if (employer.isBlank() && data.has("assignment") && data.get("assignment").isObject()) {
                employer = firstText(data.get("assignment"), "organicUnitName", "organicUnit", "institution", "name");
            }

            boolean active = parseActiveFlag(data);
            BigDecimal netIncome = firstDecimal(data, "netMonthlyIncome", "netIncome", "rendimentoLiquido", "salarioLiquido");
            BigDecimal margin = firstDecimal(data, "availableConsignableMargin", "consignableMargin", "margemConsignavel");
            if (margin.compareTo(BigDecimal.ZERO) == 0 && netIncome.compareTo(BigDecimal.ZERO) > 0) {
                margin = netIncome.multiply(new BigDecimal("0.33"));
            }

            Map<String, Object> raw = toMap(response);
            boolean found = !fullName.isBlank() || !raw.isEmpty();

            return new PublicEmployeeResult(found, active, nuit, fullName, employer, netIncome, margin, raw);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 404) {
                log.warn("NUIT {} não encontrado no SCVD como Funcionário Público.", nuit);
                return new PublicEmployeeResult(false, false, nuit, "", "",
                        BigDecimal.ZERO, BigDecimal.ZERO, Collections.emptyMap());
            }
            if (ex.getStatusCode().value() == 401) {
                cachedAccessToken = null;
            }
            throw ex;
        }
    }

    @Override
    @CircuitBreaker(name = "scvd")
    @Retry(name = "scvd")
    public ScvdBiometricResult validateBiometricsWithScvd(String nuit, byte[] imageBytes, String filename) {
        String bearer = getAccessToken();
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

        MultiValueMap<String, Object> multipartBody = new LinkedMultiValueMap<>();
        multipartBody.add("File", new HttpEntity<>(fileResource, fileHeaders));
        multipartBody.add("Document", documentJson);

        try {
            JsonNode response = restClient.post()
                    .uri(props.getBiometricValidatePath())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(multipartBody)
                    .retrieve()
                    .body(JsonNode.class);

            Map<String, Object> raw = toMap(response);
            boolean validated = parseBiometricValid(response);
            Double score = parseBiometricScore(response);
            String msg = firstText(response, "message", "status", "description");
            if (msg.isBlank()) {
                msg = validated ? "Validação biométrica confirmada pelo SCVD." : "Validação biométrica rejeitada pelo SCVD.";
            }

            return new ScvdBiometricResult(validated, score, msg, raw);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 401) {
                cachedAccessToken = null;
            }
            if (ex.getStatusCode().is4xxClientError()) {
                log.warn("SCVD rejeitou validação biométrica para NUIT {}: HTTP {}", nuit, ex.getStatusCode().value());
                return new ScvdBiometricResult(false, null,
                        "Validação biométrica rejeitada pelo SCVD (HTTP " + ex.getStatusCode().value() + ").",
                        Collections.emptyMap());
            }
            throw ex;
        }
    }

    @Override
    @CircuitBreaker(name = "scvd")
    @Retry(name = "scvd")
    public ScvdFixationOrderDto submitFixationOrder(ScvdFixationSubmitRequest request) {
        if (!"real".equalsIgnoreCase(props.getFixationMode())) {
            return mockFixationStore.submit(request);
        }
        String bearer = getAccessToken();
        JsonNode response = restClient.post()
                .uri(props.getFixationSubmitPath())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(JsonNode.class);
        return parseFixationOrder(response, request.nuit(), request.requestedAmountMzn(),
                request.termMonths(), request.monthlyInstallmentMzn(), "PENDING_FAE_APPROVAL");
    }

    @Override
    @CircuitBreaker(name = "scvd")
    @Retry(name = "scvd")
    public List<ScvdFixationOrderDto> listFixationOrdersByNuit(String nuit) {
        if (!"real".equalsIgnoreCase(props.getFixationMode())) {
            return mockFixationStore.listByNuit(nuit);
        }
        String bearer = getAccessToken();
        JsonNode response = restClient.get()
                .uri(props.getFixationListByNuitPath(), nuit)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(JsonNode.class);

        if (response == null) return List.of();
        JsonNode arrayNode = response.isArray() ? response
                : (response.has("data") && response.get("data").isArray() ? response.get("data") : null);
        if (arrayNode == null) return List.of();

        List<ScvdFixationOrderDto> result = new ArrayList<>();
        for (JsonNode item : arrayNode) {
            result.add(parseFixationOrder(item, nuit, null, 0, null, "PENDING_FAE_APPROVAL"));
        }
        return result;
    }

    @Override
    @CircuitBreaker(name = "scvd")
    @Retry(name = "scvd")
    public ScvdFixationOrderDto decideFixationOrder(String scvdOrderId, ScvdFixationDecisionRequest request) {
        if (!"real".equalsIgnoreCase(props.getFixationMode())) {
            return mockFixationStore.decide(scvdOrderId, request);
        }
        String bearer = getAccessToken();
        boolean isApprove = "APPROVE".equalsIgnoreCase(request.decision());
        String path = isApprove ? props.getFixationApprovePath() : props.getFixationRejectPath();

        JsonNode response = restClient.post()
                .uri(path, scvdOrderId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(JsonNode.class);

        return parseFixationOrder(response, request.nuit(), null, 0, null,
                isApprove ? "APPROVED_BY_FAE" : "REJECTED_BY_FAE");
    }

    private ScvdFixationOrderDto parseFixationOrder(JsonNode node, String fallbackNuit,
                                                    BigDecimal fallbackAmount, int fallbackTerm,
                                                    BigDecimal fallbackInstallment, String fallbackStatus) {
        JsonNode data = (node != null && node.has("data") && node.get("data").isObject()) ? node.get("data") : node;
        String orderId = firstText(data, "scvdOrderId", "orderId", "id", "reference", "code");
        String nuit = firstText(data, "nuit", "employeeNuit");
        String institution = firstText(data, "institutionName", "bankName", "institution");
        BigDecimal amount = firstDecimal(data, "requestedAmountMzn", "amount", "montante");
        BigDecimal installment = firstDecimal(data, "monthlyInstallmentMzn", "installment", "prestacao");
        int term = (data != null && data.hasNonNull("termMonths")) ? data.get("termMonths").asInt(fallbackTerm) : fallbackTerm;
        String status = firstText(data, "status", "state", "estado");

        return new ScvdFixationOrderDto(
                orderId.isBlank() ? "SCVD-UNKNOWN" : orderId,
                nuit.isBlank() ? fallbackNuit : nuit,
                institution.isBlank() ? "Banco Smart" : institution,
                amount.compareTo(BigDecimal.ZERO) > 0 ? amount : fallbackAmount,
                term,
                installment.compareTo(BigDecimal.ZERO) > 0 ? installment : fallbackInstallment,
                status.isBlank() ? fallbackStatus : status,
                Instant.now(),
                toMap(node)
        );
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
        String status = firstText(node, "status", "state", "situacao");
        if (!status.isBlank()) {
            String upper = status.toUpperCase();
            return !upper.contains("INACT") && !upper.contains("SUSP") && !upper.contains("CANCEL");
        }
        return true;
    }

    private boolean parseBiometricValid(JsonNode node) {
        if (node == null) return false;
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
        return objectMapper.convertValue(node, new TypeReference<>() {});
    }
}
