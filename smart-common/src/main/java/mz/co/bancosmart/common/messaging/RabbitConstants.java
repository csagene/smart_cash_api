package mz.co.bancosmart.common.messaging;

public final class RabbitConstants {

    private RabbitConstants() {}

    public static final String EVENTS_EXCHANGE = "bancosmart.events";
    public static final String AUDIT_QUEUE = "bancosmart.audit.queue";
    public static final String AUDIT_ROUTING_KEY = "audit.event";
}
