package mz.co.bancosmart.credit.domain;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * Regista cada tentativa de consulta ao Gateway de Fixação (agendada ou manual)
 * para manter um histórico completo de auditoria por pedido.
 */
@Entity
@Table(name = "fixation_poll_history")
public class FixationPollHistoryEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "application_id", nullable = false, length = 40)
    private String applicationId;

    @Column(name = "bank_reference", length = 40)
    private String bankReference;

    @Column(name = "gateway_business_code", length = 80)
    private String gatewayBusinessCode;

    @Column(name = "status_code", length = 16)
    private String statusCode;

    @Column(name = "gateway_status", nullable = false, length = 40)
    private String gatewayStatus;

    @Column(name = "message", length = 500)
    private String message;

    @Column(name = "trigger_source", nullable = false, length = 30)
    private String triggerSource = "SCHEDULED";

    @Column(name = "polled_at", nullable = false)
    private Instant polledAt = Instant.now();

    public Long getId() { return id; }
    public String getApplicationId() { return applicationId; }
    public void setApplicationId(String applicationId) { this.applicationId = applicationId; }
    public String getBankReference() { return bankReference; }
    public void setBankReference(String bankReference) { this.bankReference = bankReference; }
    public String getGatewayBusinessCode() { return gatewayBusinessCode; }
    public void setGatewayBusinessCode(String gatewayBusinessCode) { this.gatewayBusinessCode = gatewayBusinessCode; }
    public String getStatusCode() { return statusCode; }
    public void setStatusCode(String statusCode) { this.statusCode = statusCode; }
    public String getGatewayStatus() { return gatewayStatus; }
    public void setGatewayStatus(String gatewayStatus) { this.gatewayStatus = gatewayStatus; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public String getTriggerSource() { return triggerSource; }
    public void setTriggerSource(String triggerSource) { this.triggerSource = triggerSource; }
    public Instant getPolledAt() { return polledAt; }
    public void setPolledAt(Instant polledAt) { this.polledAt = polledAt; }
}
