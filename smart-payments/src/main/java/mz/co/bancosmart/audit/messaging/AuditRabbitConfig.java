package mz.co.bancosmart.audit.messaging;

import mz.co.bancosmart.common.messaging.RabbitConstants;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "bancosmart.messaging.rabbitmq-enabled", havingValue = "true")
public class AuditRabbitConfig {

    @Bean
    public TopicExchange bancoSmartEventsExchange() {
        return new TopicExchange(RabbitConstants.EVENTS_EXCHANGE, true, false);
    }

    @Bean
    public Queue auditQueue() {
        return new Queue(RabbitConstants.AUDIT_QUEUE, true);
    }

    @Bean
    public Binding auditBinding(Queue auditQueue, TopicExchange bancoSmartEventsExchange) {
        return BindingBuilder.bind(auditQueue).to(bancoSmartEventsExchange).with("audit.#");
    }

    @Bean
    public MessageConverter jackson2JsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}
