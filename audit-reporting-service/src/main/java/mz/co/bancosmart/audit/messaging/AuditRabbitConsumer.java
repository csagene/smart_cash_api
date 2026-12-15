package mz.co.bancosmart.audit.messaging;

import mz.co.bancosmart.audit.service.AuditLedgerService;
import mz.co.bancosmart.common.dto.AuditEventDto;
import mz.co.bancosmart.common.messaging.RabbitConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "bancosmart.messaging.rabbitmq-enabled", havingValue = "true")
public class AuditRabbitConsumer {

    private static final Logger log = LoggerFactory.getLogger(AuditRabbitConsumer.class);
    private final AuditLedgerService ledgerService;

    public AuditRabbitConsumer(AuditLedgerService ledgerService) {
        this.ledgerService = ledgerService;
    }

    @RabbitListener(queues = RabbitConstants.AUDIT_QUEUE)
    public void onAuditEvent(AuditEventDto event) {
        var saved = ledgerService.appendEvent(event);
        log.info("Evento RabbitMQ gravado na trilha SHA-256: seq={} service={} action={}",
                saved.getSequenceNum(), saved.getServiceName(), saved.getAction());
    }
}
