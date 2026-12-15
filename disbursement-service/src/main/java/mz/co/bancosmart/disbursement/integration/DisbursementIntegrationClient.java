package mz.co.bancosmart.disbursement.integration;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import mz.co.bancosmart.common.dto.AuditEventDto;
import mz.co.bancosmart.common.dto.DisbursedCallbackRequest;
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
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Instant;

@Component
public class DisbursementIntegrationClient {

    private static final Logger log = LoggerFactory.getLogger(DisbursementIntegrationClient.class);

    private final RestClient creditRestClient;
    private final RabbitTemplate rabbitTemplate;

    @Value("${bancosmart.integration.remote-calls-enabled:false}")
    private boolean remoteCallsEnabled;

    @Value("${bancosmart.messaging.rabbitmq-enabled:false}")
    private boolean rabbitEnabled;

    @Value("${bancosmart.security.internal-key:BancoSmart-Internal-Service-Key-2026}")
    private String internalKey;

    public DisbursementIntegrationClient(
            RestClient.Builder builder,
            @Value("${bancosmart.services.credit-url:http://localhost:8083}") String creditUrl,
            @Autowired(required = false) RabbitTemplate rabbitTemplate) {
        this.creditRestClient = builder.baseUrl(creditUrl).build();
        this.rabbitTemplate = rabbitTemplate;
    }

    @CircuitBreaker(name = "creditService", fallbackMethod = "notifyDisbursedFallback")
    @Retry(name = "creditService")
    public void notifyCreditDisbursed(String applicationId, String disbursementId,
                                      String channel, String destinationReference) {
        if (!remoteCallsEnabled) {
            return;
        }
        creditRestClient.patch()
                .uri("/api/v1/credits/{applicationId}/disbursed", applicationId)
                .header(RbacHelper.HEADER_INTERNAL_KEY, internalKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new DisbursedCallbackRequest(disbursementId, channel, destinationReference))
                .retrieve()
                .toBodilessEntity();
        log.info("Desembolso {} notificado ao credit-orchestrator para pedido {}", disbursementId, applicationId);
    }

    public void notifyDisbursedFallback(String applicationId, String disbursementId,
                                        String channel, String destinationReference, Throwable ex) {
        log.warn("Fallback ao notificar desembolso {} ao credit-orchestrator: {}", disbursementId, ex.getMessage());
    }

    public void publishAudit(String action, String actorId, String actorRole,
                             String nuit, String referenceId, String summary) {
        if (!rabbitEnabled || rabbitTemplate == null) {
            return;
        }
        try {
            AuditEventDto event = new AuditEventDto(
                    "disbursement-service", action, actorId, actorRole,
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
