package mz.co.bancosmart.credit.integration;

import mz.co.bancosmart.common.enums.CreditApplicationStatus;
import mz.co.bancosmart.credit.domain.CreditApplicationEntity;
import mz.co.bancosmart.credit.domain.FixationPollHistoryEntity;
import mz.co.bancosmart.credit.repository.CreditApplicationRepository;
import mz.co.bancosmart.credit.repository.FixationPollHistoryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tarefa agendada (de 2 em 2 minutos) que consulta POST /gatewayapi/services/api/v1.0/response,
 * regista o histórico completo de cada consulta em fixation_poll_history e acciona
 * automaticamente o desembolso quando a fixação é confirmada (statusCode = "02").
 */
@Component
public class FixationResponsePollingTask {

    private static final Logger log = LoggerFactory.getLogger(FixationResponsePollingTask.class);

    private final FixationGatewayClient gatewayClient;
    private final FixationGatewayProperties properties;
    private final CreditApplicationRepository creditRepo;
    private final FixationPollHistoryRepository historyRepo;
    private final CreditIntegrationClient integrationClient;

    public FixationResponsePollingTask(FixationGatewayClient gatewayClient,
                                       FixationGatewayProperties properties,
                                       CreditApplicationRepository creditRepo,
                                       FixationPollHistoryRepository historyRepo,
                                       CreditIntegrationClient integrationClient) {
        this.gatewayClient = gatewayClient;
        this.properties = properties;
        this.creditRepo = creditRepo;
        this.historyRepo = historyRepo;
        this.integrationClient = integrationClient;
    }

    @Scheduled(
            fixedDelayString = "${bancosmart.fixation-gateway.poll-fixed-delay-ms:120000}",
            initialDelayString = "${bancosmart.fixation-gateway.poll-initial-delay-ms:20000}"
    )
    public void scheduledPollFixationResponses() {
        if (!gatewayClient.isEnabled()) {
            return;
        }
        try {
            Map<String, Object> summary = syncPendingResponsesNow("SCHEDULED");
            int checked = (int) summary.getOrDefault("checked", 0);
            if (checked > 0) {
                log.info("Polling Gateway de Fixação (2 min) concluído: {}", summary);
            }
        } catch (Exception e) {
            log.warn("Falha no polling agendado do Gateway de Fixação: {}", e.getMessage());
        }
    }

    public Map<String, Object> syncPendingResponsesNow() {
        return syncPendingResponsesNow("MANUAL");
    }

    public Map<String, Object> syncPendingResponsesNow(String triggerSource) {
        List<CreditApplicationEntity> pending = creditRepo
                .findByFixationGatewayStatusAndGatewayBusinessCodeIsNotNull("SUBMITTED");

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("checked", pending.size());
        summary.put("triggerSource", triggerSource);

        if (pending.isEmpty()) {
            summary.put("updated", 0);
            summary.put("fixed", 0);
            summary.put("autoDisbursed", 0);
            summary.put("rejected", 0);
            summary.put("stillPending", 0);
            return summary;
        }

        List<String> businessCodes = pending.stream()
                .map(CreditApplicationEntity::getGatewayBusinessCode)
                .distinct()
                .toList();

        Map<String, FixationGatewayClient.FixationResponseItem> responses =
                gatewayClient.queryFixationResponses(businessCodes);

        int updated = 0;
        int fixed = 0;
        int autoDisbursed = 0;
        int rejected = 0;
        int stillPending = 0;

        for (CreditApplicationEntity app : pending) {
            FixationGatewayClient.FixationResponseItem item = responses.get(app.getGatewayBusinessCode());
            if (item == null || item.statusCode() == null) {
                recordHistory(app, null, "SUBMITTED",
                        "Sem resposta definitiva nesta verificação (ainda em fila).", triggerSource);
                stillPending++;
                continue;
            }

            String code = item.statusCode().trim();
            app.setFixationStatusCode(code);
            app.setFixationGatewayMessage(item.message());

            if ("02".equals(code)) {
                app.setFixationGatewayStatus("FIXED");
                app.setStatus(CreditApplicationStatus.MRF_CONFIRMED);
                app.setFixationRespondedAt(Instant.now());
                creditRepo.save(app);
                fixed++;
                updated++;

                recordHistory(app, code, "FIXED",
                        item.message() != null ? item.message() : "Fixação confirmada com sucesso.",
                        triggerSource);

                integrationClient.publishAudit(
                        "FIXATION_CONFIRMED_BY_GATEWAY",
                        "fixation-polling-task",
                        "ROLE_SYSTEM",
                        app.getNuit(),
                        app.getApplicationId(),
                        "Fixação confirmada pelo Gateway (businessCode=" + app.getGatewayBusinessCode()
                                + ", bankReference=" + app.getBankReference() + ", statusCode=02)."
                );

                // Desembolso automático para a conta / carteira seleccionada pelo cliente
                if (properties.isAutoDisburseOnFixed() && app.getStatus() != CreditApplicationStatus.DISBURSED) {
                    boolean disbursed = integrationClient.triggerAutomaticDisbursement(app);
                    if (disbursed) {
                        app.setStatus(CreditApplicationStatus.DISBURSED);
                        creditRepo.save(app);
                        autoDisbursed++;
                        recordHistory(app, code, "DISBURSED",
                                "Desembolso automático efectuado para " + app.getDisbursementChannel()
                                        + " (" + app.getDestinationReference() + ").",
                                triggerSource);
                    } else {
                        recordHistory(app, code, "FIXED",
                                "Fixação confirmada, mas o desembolso automático falhou — disponível para execução manual em Desembolsos.",
                                triggerSource);
                    }
                }
            } else if ("01".equals(code)) {
                creditRepo.save(app);
                recordHistory(app, code, "SUBMITTED",
                        item.message() != null ? item.message() : "Pedido ainda em processamento na folha salarial.",
                        triggerSource);
                stillPending++;
            } else {
                app.setFixationGatewayStatus("REJECTED_BY_GATEWAY");
                app.setFixationRespondedAt(Instant.now());
                creditRepo.save(app);
                rejected++;
                updated++;

                recordHistory(app, code, "REJECTED_BY_GATEWAY",
                        item.message() != null ? item.message() : "Pedido rejeitado na verificação de fixação (código " + code + ").",
                        triggerSource);

                integrationClient.publishAudit(
                        "FIXATION_REJECTED_BY_GATEWAY",
                        "fixation-polling-task",
                        "ROLE_SYSTEM",
                        app.getNuit(),
                        app.getApplicationId(),
                        "Fixação rejeitada pelo Gateway (businessCode=" + app.getGatewayBusinessCode()
                                + ", statusCode=" + code + ", msg=" + item.message() + ")."
                );
            }
        }

        summary.put("updated", updated);
        summary.put("fixed", fixed);
        summary.put("autoDisbursed", autoDisbursed);
        summary.put("rejected", rejected);
        summary.put("stillPending", stillPending);
        return summary;
    }

    private void recordHistory(CreditApplicationEntity app,
                               String statusCode,
                               String gatewayStatus,
                               String message,
                               String triggerSource) {
        try {
            FixationPollHistoryEntity entry = new FixationPollHistoryEntity();
            entry.setApplicationId(app.getApplicationId());
            entry.setBankReference(app.getBankReference());
            entry.setGatewayBusinessCode(app.getGatewayBusinessCode());
            entry.setStatusCode(statusCode);
            entry.setGatewayStatus(gatewayStatus);
            entry.setMessage(message != null && message.length() > 500 ? message.substring(0, 500) : message);
            entry.setTriggerSource(triggerSource != null ? triggerSource : "SCHEDULED");
            entry.setPolledAt(Instant.now());
            historyRepo.save(entry);
        } catch (Exception ex) {
            log.warn("Falha ao gravar histórico de consulta de fixação para {}: {}",
                    app.getApplicationId(), ex.getMessage());
        }
    }
}
