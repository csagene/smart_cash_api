package mz.co.bancosmart.approval.integration;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import mz.co.bancosmart.common.dto.ApiResponse;
import mz.co.bancosmart.common.dto.AuditEventDto;
import mz.co.bancosmart.common.dto.FaeDecisionCallbackRequest;
import mz.co.bancosmart.common.dto.ScadTokenGenerateRequest;
import mz.co.bancosmart.common.dto.ScadTokenGenerateResponse;
import mz.co.bancosmart.common.dto.ScadTokenQueryResponse;
import mz.co.bancosmart.common.dto.ScadTokenRequest;
import mz.co.bancosmart.common.dto.ScvdFixationDecisionRequest;
import mz.co.bancosmart.common.dto.ScvdFixationOrderDto;
import mz.co.bancosmart.common.messaging.RabbitConstants;
import mz.co.bancosmart.common.security.RbacHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Component
public class WebApprovalIntegrationClient {

    private static final Logger log = LoggerFactory.getLogger(WebApprovalIntegrationClient.class);

    private final RestClient identityRestClient;
    private final RestClient creditRestClient;
    private final RabbitTemplate rabbitTemplate;

    @Value("${bancosmart.integration.remote-calls-enabled:false}")
    private boolean remoteCallsEnabled;

    @Value("${bancosmart.messaging.rabbitmq-enabled:false}")
    private boolean rabbitEnabled;

    @Value("${bancosmart.security.internal-key:BancoSmart-Internal-Service-Key-2026}")
    private String internalKey;

    public WebApprovalIntegrationClient(
            RestClient.Builder builder,
            @Value("${bancosmart.services.identity-url:http://localhost:8081}") String identityUrl,
            @Value("${bancosmart.services.credit-url:http://localhost:8083}") String creditUrl,
            @Autowired(required = false) RabbitTemplate rabbitTemplate) {
        this.identityRestClient = builder.baseUrl(identityUrl).build();
        this.creditRestClient = builder.baseUrl(creditUrl).build();
        this.rabbitTemplate = rabbitTemplate;
    }

    /**
     * Delega a validação facial do link seguro ao identity-scvd-service (que chama o SCVD oficial).
     */
    @CircuitBreaker(name = "identityService")
    @Retry(name = "identityService")
    public boolean verifyBiometricsViaScvd(String nuit, String facialImageBase64) {
        if (!remoteCallsEnabled) {
            return true;
        }
        try {
            identityRestClient.post()
                    .uri("/api/v1/identity/verify-biometrics/base64")
                    .header(RbacHelper.HEADER_INTERNAL_KEY, internalKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("nuit", nuit, "facialImageBase64", facialImageBase64))
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (Exception ex) {
            log.warn("Validação biométrica SCVD falhou no link web para NUIT {}: {}", nuit, ex.getMessage());
            return false;
        }
    }

    /**
     * Busca os pedidos de fixação submetidos directamente da fonte de verdade (SCVD).
     */
    @CircuitBreaker(name = "identityService", fallbackMethod = "fetchOrdersFallback")
    @Retry(name = "identityService")
    public List<ScvdFixationOrderDto> fetchFixationOrdersFromScvd(String nuit) {
        if (!remoteCallsEnabled) {
            return List.of();
        }
        ApiResponse<List<ScvdFixationOrderDto>> res = identityRestClient.get()
                .uri("/api/v1/identity/scvd/fixations/{nuit}", nuit)
                .header(RbacHelper.HEADER_INTERNAL_KEY, internalKey)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        return (res != null && res.data() != null) ? res.data() : List.of();
    }

    public List<ScvdFixationOrderDto> fetchOrdersFallback(String nuit, Throwable ex) {
        log.warn("Fallback ao consultar pedidos SCVD para NUIT {}: {}", nuit, ex.getMessage());
        return List.of();
    }

    /**
     * Gera um Código de Crédito SCAD (enviado por SMS ao FAE) via smart-auth.
     */
    @CircuitBreaker(name = "identityService")
    public ScadTokenGenerateResponse generateScadCreditCode(String nuit, String organico,
                                                            String numeroTelefone, boolean shareMyInfo) {
        if (!remoteCallsEnabled) {
            return new ScadTokenGenerateResponse("credsmart-MOCK01", nuit, "Mock SCAD token generated");
        }
        ApiResponse<ScadTokenGenerateResponse> res = identityRestClient.post()
                .uri("/api/v1/identity/credit-codes/generate")
                .header(RbacHelper.HEADER_INTERNAL_KEY, internalKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new ScadTokenGenerateRequest("credito_funcionario", nuit, organico, numeroTelefone, shareMyInfo))
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        return res != null ? res.data() : null;
    }

    /**
     * Valida e consome um Código de Crédito SCAD (uso único) via smart-auth.
     */
    @CircuitBreaker(name = "identityService")
    public ScadTokenQueryResponse validateScadCreditCode(String creditCode) {
        if (!remoteCallsEnabled) {
            return new ScadTokenQueryResponse(
                    creditCode, true, null, null, "credito_funcionario", null,
                    "banco-smart", "smart-cash-app", String.valueOf(Instant.now().toEpochMilli()),
                    "Mock SCAD token validated", null, null, null, null, null, null, null,
                    "Activo", null, null, List.of(), null
            );
        }
        ApiResponse<ScadTokenQueryResponse> res = identityRestClient.post()
                .uri("/api/v1/identity/credit-codes/validate")
                .header(RbacHelper.HEADER_INTERNAL_KEY, internalKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new ScadTokenRequest(creditCode))
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        return res != null ? res.data() : null;
    }

    /**
     * Envia a decisão (APPROVE / REJECT) directamente ao SCVD após validação Biométrica + OTP.
     */
    @CircuitBreaker(name = "identityService", fallbackMethod = "sendDecisionToScvdFallback")
    @Retry(name = "identityService")
    public void sendDecisionToScvd(String scvdOrderId, String decision, String nuit) {
        if (!remoteCallsEnabled) {
            return;
        }
        identityRestClient.post()
                .uri("/api/v1/identity/scvd/fixations/{scvdOrderId}/decision", scvdOrderId)
                .header(RbacHelper.HEADER_INTERNAL_KEY, internalKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new ScvdFixationDecisionRequest(decision, nuit, true, "Decisão FAE confirmada via Biometria SCVD + OTP"))
                .retrieve()
                .toBodilessEntity();
        log.info("Decisão ({}) enviada directamente ao SCVD para pedido {}", decision, scvdOrderId);
    }

    public void sendDecisionToScvdFallback(String scvdOrderId, String decision, String nuit, Throwable ex) {
        log.warn("Fallback ao enviar decisão {} ao SCVD para {}: {}", decision, scvdOrderId, ex.getMessage());
    }

    @CircuitBreaker(name = "creditService", fallbackMethod = "notifyDecisionFallback")
    @Retry(name = "creditService")
    public void notifyCreditOrchestrator(String applicationId, String decision, String webToken) {
        if (!remoteCallsEnabled) {
            return;
        }
        creditRestClient.patch()
                .uri("/api/v1/credits/{applicationId}/fae-decision", applicationId)
                .header(RbacHelper.HEADER_INTERNAL_KEY, internalKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new FaeDecisionCallbackRequest(decision, webToken))
                .retrieve()
                .toBodilessEntity();
        log.info("Histórico local actualizado no credit-orchestrator-service para {}: {}", applicationId, decision);
    }

    public void notifyDecisionFallback(String applicationId, String decision, String webToken, Throwable ex) {
        log.warn("Fallback ao actualizar histórico no credit-orchestrator para {}: {}", applicationId, ex.getMessage());
    }

    public void publishAudit(String action, String faeNuit, String applicationId, String summary) {
        if (!rabbitEnabled || rabbitTemplate == null) {
            return;
        }
        try {
            AuditEventDto event = new AuditEventDto(
                    "web-approval-otp-service", action, faeNuit, RbacHelper.ROLE_FAE,
                    faeNuit, applicationId, "web-app", "fae-browser", summary, Instant.now()
            );
            rabbitTemplate.convertAndSend(RabbitConstants.EVENTS_EXCHANGE, RabbitConstants.AUDIT_ROUTING_KEY, event);
        } catch (Exception ex) {
            log.warn("Falha ao publicar evento RabbitMQ: {}", ex.getMessage());
        }
    }
}
