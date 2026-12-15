package mz.co.bancosmart.disbursement.domain;

import jakarta.persistence.*;
import mz.co.bancosmart.common.enums.CreditApplicationStatus;
import mz.co.bancosmart.common.enums.DisbursementChannel;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "disbursements")
public class DisbursementEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "disbursement_id", nullable = false, unique = true, length = 40)
    private String disbursementId;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 120)
    private String idempotencyKey;

    @Column(name = "application_id", nullable = false, length = 40)
    private String applicationId;

    @Column(name = "fae_nuit", nullable = false, length = 20)
    private String faeNuit;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, length = 30)
    private DisbursementChannel channel;

    @Column(name = "destination_reference", nullable = false, length = 80)
    private String destinationReference;

    @Column(name = "amount_mzn", nullable = false, precision = 14, scale = 2)
    private BigDecimal amountMzn;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 40)
    private CreditApplicationStatus status;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt = Instant.now();

    public DisbursementEntity() {}

    public String getDisbursementId() { return disbursementId; }
    public void setDisbursementId(String disbursementId) { this.disbursementId = disbursementId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public String getApplicationId() { return applicationId; }
    public void setApplicationId(String applicationId) { this.applicationId = applicationId; }
    public String getFaeNuit() { return faeNuit; }
    public void setFaeNuit(String faeNuit) { this.faeNuit = faeNuit; }
    public DisbursementChannel getChannel() { return channel; }
    public void setChannel(DisbursementChannel channel) { this.channel = channel; }
    public String getDestinationReference() { return destinationReference; }
    public void setDestinationReference(String destinationReference) { this.destinationReference = destinationReference; }
    public BigDecimal getAmountMzn() { return amountMzn; }
    public void setAmountMzn(BigDecimal amountMzn) { this.amountMzn = amountMzn; }
    public CreditApplicationStatus getStatus() { return status; }
    public void setStatus(CreditApplicationStatus status) { this.status = status; }
    public Instant getProcessedAt() { return processedAt; }
}
