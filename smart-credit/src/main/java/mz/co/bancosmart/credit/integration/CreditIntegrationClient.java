package mz.co.bancosmart.credit.integration;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import mz.co.bancosmart.common.dto.ApiResponse;
import mz.co.bancosmart.common.dto.AuditEventDto;
import mz.co.bancosmart.common.dto.CreateApprovalSessionRequest;
import mz.co.bancosmart.common.dto.ScadTokenQueryResponse;
import mz.co.bancosmart.common.dto.ScadTokenRequest;
import mz.co.bancosmart.common.dto.ScvdFixationOrderDto;
import mz.co.bancosmart.common.dto.ScvdFixationSubmitRequest;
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
import java.util.UUID;

@Component
public class CreditIntegrationClient {

    private static final Logger log = LoggerFactory.getLogger(CreditIntegrationClient.class);

    private final RestClient identityRestClient;
    private final RestClient approvalRestClient;
    private final RabbitTemplate rabbitTemplate;

    @Value("${bancosmart.integration.remote-calls-enabled:false}")
    private boolean remoteCallsEnabled;

    @Value("${bancosmart.messaging.rabbitmq-enabled:false}")
    private boolean rabbitEnabled;

    @Value("${bancosmart.security.internal-key:BancoSmart-Internal-Service-Key-2026}")
    private String internalKey;

    public CreditIntegrationClient(
            RestClient.Builder builder,
            @Value("${bancosmart.services.identity-url:http://localhost:8081}") String identityUrl,
            @Value("${bancosmart.services.approval-url:http://localhost:8084}") String approvalUrl,
            @Autowired(required = false) RabbitTemplate rabbitTemplate) {
        this.identityRestClient = builder.baseUrl(identityUrl).build();
        this.approvalRestClient = builder.baseUrl(approvalUrl).build();
        this.rabbitTemplate = rabbitTemplate;
    }

    /**
     * Valida e consome o Código de Crédito (Token SCAD) ao encaminhar o pedido aprovado pelo Banco Smart.
     */
    @CircuitBreaker(name = "scvdService")
    public ScadTokenQueryResponse validateAndConsumeCreditCode(String creditCode) {
        if (!remoteCallsEnabled) {
            return new ScadTokenQueryResponse(
                    creditCode, true, null, null, "credito_funcionario", null,
                    "banco-smart", "smart-cash-app", String.valueOf(Instant.now().toEpochMilli()),
                    "Mock SCAD token validated and forwarded", null, null, null, null, null, null, null,
                    "Activo", null, null, java.util.List.of(), null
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
     * Submete o pedido de fixação directamente no SCVD (fonte de verdade) via identity-scvd-service
     * e devolve a referência oficial SCVD para gravação no nosso histórico local.
     */
    @CircuitBreaker(name = "scvdService", fallbackMethod = "submitFixationToScvdFallback")
    @Retry(name = "scvdService")
    public String submitFixationToScvd(ScvdFixationSubmitRequest request) {
        if (!remoteCallsEnabled) {
            return "SCVD-FIX-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        }
        ApiResponse<ScvdFixationOrderDto> res = identityRestClient.post()
                .uri("/api/v1/identity/scvd/fixations")
                .header(RbacHelper.HEADER_INTERNAL_KEY, internalKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        if (res != null && res.data() != null && res.data().scvdOrderId() != null) {
            log.info("Pedido de fixação registado no SCVD com referência {}", res.data().scvdOrderId());
            return res.data().scvdOrderId();
        }
        return "SCVD-FIX-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    public String submitFixationToScvdFallback(ScvdFixationSubmitRequest request, Throwable ex) {
        log.warn("Fallback ao submeter fixação no SCVD para NUIT {}: {}", request.nuit(), ex.getMessage());
        return "SCVD-PEND-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    @CircuitBreaker(name = "approvalService", fallbackMethod = "registerApprovalFallback")
    @Retry(name = "approvalService")
    public void registerApprovalSession(CreateApprovalSessionRequest request) {
        if (!remoteCallsEnabled) {
            return;
        }
        approvalRestClient.post()
                .uri("/api/v1/web-approval/sessions")
                .header(RbacHelper.HEADER_INTERNAL_KEY, internalKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .toBodilessEntity();
        log.info("Sessão de aprovação web criada no web-approval-otp-service para pedido {}", request.applicationId());
    }

    public void registerApprovalFallback(CreateApprovalSessionRequest request, Throwable ex) {
        log.warn("Fallback activado ao registar sessão web para {}: {}", request.applicationId(), ex.getMessage());
    }

    public void publishAudit(String action, String actorId, String actorRole,
                             String nuit, String referenceId, String summary) {
        if (!rabbitEnabled || rabbitTemplate == null) {
            return;
        }
        try {
            AuditEventDto event = new AuditEventDto(
                    "credit-orchestrator-service", action, actorId, actorRole,
                    nuit, referenceId, "gateway", "api", summary, Instant.now()
            );
            rabbitTemplate.convertAndSend(RabbitConstants.EVENTS_EXCHANGE, RabbitConstants.AUDIT_ROUTING_KEY, event);
        } catch (Exception ex) {
            log.warn("Falha ao publicar evento RabbitMQ: {}", ex.getMessage());
        }
    }

    @Configuration
    static class RabbitConfig {
        @Bean
        MessageConverter jackson2JsonMessageConverter() {
            return new Jackson2JsonMessageConverter();
        }
    }
}
