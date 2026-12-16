package mz.co.bancosmart.identity.messaging;

import mz.co.bancosmart.common.dto.AuditEventDto;
import mz.co.bancosmart.common.messaging.RabbitConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class IdentityAuditPublisher {

    private static final Logger log = LoggerFactory.getLogger(IdentityAuditPublisher.class);

    @Value("${bancosmart.messaging.rabbitmq-enabled:false}")
    private boolean rabbitEnabled;

    private final RabbitTemplate rabbitTemplate;

    public IdentityAuditPublisher(@Autowired(required = false) RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publish(String action, String actorId, String actorRole, String nuit, String summary) {
        if (!rabbitEnabled || rabbitTemplate == null) {
            return;
        }
        try {
            AuditEventDto event = new AuditEventDto(
                    "identity-scvd-service", action, actorId, actorRole, nuit,
                    nuit, "gateway", "scvd-client", summary, Instant.now()
            );
            rabbitTemplate.convertAndSend(RabbitConstants.EVENTS_EXCHANGE, RabbitConstants.AUDIT_ROUTING_KEY, event);
        } catch (Exception ex) {
            log.warn("Falha ao publicar evento de auditoria no RabbitMQ: {}", ex.getMessage());
        }
    }
}
