package mz.co.bancosmart.credit.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import mz.co.bancosmart.credit.domain.CreditApplicationEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.math.RoundingMode;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cliente HTTP oficial do Gateway de Fixação de Descontos (172.31.4.151:8081):
 * - POST /secure/autenticate (JWT devolvido no header Authorization)
 * - POST /request (submissão do pedido de fixação de desconto)
 * - POST /response (consulta do estado dos pedidos submetidos por businessCodes)
 */
@Component
public class FixationGatewayClient {

    private static final Logger log = LoggerFactory.getLogger(FixationGatewayClient.class);

    public record FixationSubmitResult(
            boolean success,
            String businessCode,
            String statusCode,
            String message
    ) {}

    public record FixationResponseItem(
            String businessCode,
            String statusCode,
            String message
    ) {}

    private final FixationGatewayProperties props;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    private volatile String cachedToken;
    private volatile Instant tokenExpiresAt = Instant.EPOCH;

    public FixationGatewayClient(FixationGatewayProperties props, ObjectMapper objectMapper) {
        this.props = props;
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10_000);
        factory.setReadTimeout(30_000);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    public boolean isEnabled() {
        return props.isEnabled();
    }

    /**
     * Autentica no Gateway de Fixação (POST /secure/autenticate) e extrai o Bearer JWT do header Authorization.
     */
    public synchronized String getAccessToken(boolean forceRefresh) {
        if (!forceRefresh && cachedToken != null && Instant.now().isBefore(tokenExpiresAt)) {
            return cachedToken;
        }

        String authUrl = trimTrailingSlash(props.getBaseUrl()) + "/secure/autenticate";
        String basicHeader = props.getBasicAuth().startsWith("Basic ")
                ? props.getBasicAuth()
                : "Basic " + props.getBasicAuth();

        ResponseEntity<String> response = restClient.post()
                .uri(authUrl)
                .header(HttpHeaders.AUTHORIZATION, basicHeader)
                .contentType(MediaType.APPLICATION_JSON)
                .retrieve()
                .toEntity(String.class);

        String authHeader = response.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        String token = null;
        if (authHeader != null && !authHeader.isBlank()) {
            token = authHeader.replaceFirst("(?i)^Bearer\\s+", "").trim();
        } else if (response.getBody() != null && !response.getBody().isBlank()) {
            try {
                JsonNode node = objectMapper.readTree(response.getBody());
                if (node.hasNonNull("token")) token = node.get("token").asText();
                else if (node.hasNonNull("access_token")) token = node.get("access_token").asText();
            } catch (Exception ignored) {
                token = response.getBody().trim();
            }
        }

        if (token == null || token.isBlank()) {
            throw new IllegalStateException("Gateway de Fixação não devolveu o token JWT no header Authorization.");
        }

        this.cachedToken = token;
        // Token tem TTL de 30 minutos; renova preventivamente aos 25 minutos
        this.tokenExpiresAt = Instant.now().plusSeconds(1500);
        log.info("Token JWT obtido com sucesso no Gateway de Fixação ({}).", authUrl);
        return token;
    }

    /**
     * Encaminha o pedido aprovado pelo Banco Smart para POST /request no Gateway de Fixação.
     */
    public FixationSubmitResult submitFixationRequest(CreditApplicationEntity app) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("bankReference", app.getBankReference());
        item.put("deductionCode", props.getDeductionCode());
        item.put("discountValue", app.getMonthlyInstallmentMzn().setScale(0, RoundingMode.HALF_UP).toPlainString());
        item.put("token", app.getCreditCode());
        item.put("startDate", app.getFixationStartDate());
        item.put("endDate", app.getFixationEndDate());
        item.put("operatingType", props.getOperatingType());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("transactionCode", props.getTransactionCode());
        body.put("payload", List.of(item));

        String url = trimTrailingSlash(props.getBaseUrl()) + "/request";
        log.info("[FIXATION-GATEWAY] >>> POST {} | applicationId={} | payload={}",
                url, app.getApplicationId(), toJsonSafe(body));

        String raw = executeAuthenticatedPost("/request", body);
        log.info("[FIXATION-GATEWAY] <<< POST {} | applicationId={} | response={}",
                url, app.getApplicationId(), raw);
        try {
            JsonNode root = objectMapper.readTree(raw);
            JsonNode content = root.path("success").path("content");
            if (!content.isMissingNode() && !content.isNull()) {
                String businessCode = content.path("businessCode").asText(null);
                String statusCode = content.path("statusCode").asText("01");
                String msg = "Pedido encaminhado ao Gateway de Fixação (código " + statusCode + ").";
                return new FixationSubmitResult(businessCode != null && !businessCode.isBlank(), businessCode, statusCode, msg);
            }
            String errMsg = root.path("error").path("message").asText(
                    root.path("message").asText("Resposta inesperada do Gateway de Fixação."));
            return new FixationSubmitResult(false, null, "ERR", errMsg);
        } catch (Exception e) {
            log.error("Erro ao interpretar resposta de /request do Gateway de Fixação: {}", raw, e);
            return new FixationSubmitResult(false, null, "ERR", "Erro ao interpretar resposta do Gateway: " + e.getMessage());
        }
    }

    /**
     * Consulta o estado de um ou mais pedidos enviados ao Gateway via POST /response.
     */
    public Map<String, FixationResponseItem> queryFixationResponses(List<String> businessCodes) {
        Map<String, FixationResponseItem> results = new LinkedHashMap<>();
        if (businessCodes == null || businessCodes.isEmpty()) {
            return results;
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("transactionCode", props.getTransactionCode());
        body.put("businessCodes", businessCodes);

        String url = trimTrailingSlash(props.getBaseUrl()) + "/response";
        log.info("[FIXATION-GATEWAY] >>> POST {} | payload={}", url, toJsonSafe(body));

        String raw = executeAuthenticatedPost("/response", body);
        log.info("[FIXATION-GATEWAY] <<< POST {} | response={}", url, raw);
        try {
            JsonNode root = objectMapper.readTree(raw);
            JsonNode content = root.path("success").path("content");
            if (content.isArray()) {
                for (JsonNode entry : content) {
                    String bCode = entry.path("businessCode").asText(null);
                    String sCode = entry.path("statusCode").asText(null);
                    String msg = entry.path("message").asText(
                            entry.path("description").asText(describeStatusCode(sCode)));
                    if (bCode != null && !bCode.isBlank()) {
                        results.put(bCode, new FixationResponseItem(bCode, sCode, msg));
                    }
                }
            }
        } catch (Exception e) {
            log.error("Erro ao interpretar resposta de /response do Gateway de Fixação: {}", raw, e);
        }
        return results;
    }

    public static String describeStatusCode(String statusCode) {
        if (statusCode == null) return "Sem estado retornado pelo Gateway.";
        return switch (statusCode.trim()) {
            case "01" -> "Em processamento no Gateway de Fixação.";
            case "02" -> "Desconto fixado com sucesso no Gateway.";
            case "03" -> "Fixação rejeitada pelo Gateway.";
            default -> "Estado retornado pelo Gateway: " + statusCode;
        };
    }

    private String executeAuthenticatedPost(String path, Map<String, Object> body) {
        String url = trimTrailingSlash(props.getBaseUrl()) + path;
        String token = getAccessToken(false);
        try {
            return restClient.post()
                    .uri(url)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
        } catch (HttpClientErrorException.Unauthorized ex) {
            log.warn("Token do Gateway de Fixação expirou (401). A renovar token e repetir chamada {}...", path);
            String freshToken = getAccessToken(true);
            return restClient.post()
                    .uri(url)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + freshToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
        }
    }

    private String toJsonSafe(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }

    private String trimTrailingSlash(String url) {
        if (url == null) return "";
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
