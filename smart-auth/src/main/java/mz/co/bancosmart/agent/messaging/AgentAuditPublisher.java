package mz.co.bancosmart.agent.messaging;

import mz.co.bancosmart.common.dto.AuditEventDto;
import mz.co.bancosmart.common.messaging.RabbitConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class AgentAuditPublisher {

    private static final Logger log = LoggerFactory.getLogger(AgentAuditPublisher.class);

    @Value("${bancosmart.messaging.rabbitmq-enabled:false}")
    private boolean rabbitEnabled;

    private final RabbitTemplate rabbitTemplate;

    public AgentAuditPublisher(@Autowired(required = false) RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publish(String action, String actorId, String actorRole, String agentCode, String summary) {
        if (!rabbitEnabled || rabbitTemplate == null) {
            return;
        }
        try {
            AuditEventDto event = new AuditEventDto(
                    "agent-service", action, actorId, actorRole, null,
                    agentCode, "gateway", "agent-portal", summary, Instant.now()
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
