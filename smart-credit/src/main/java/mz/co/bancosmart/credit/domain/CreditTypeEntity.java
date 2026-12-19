package mz.co.bancosmart.credit.domain;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Tipo de Crédito parametrizável do Banco Smart (adaptado do modelo CREDIT_TYPE do SNCB).
 */
@Entity
@Table(name = "credit_types")
public class CreditTypeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "code", nullable = false, unique = true, length = 40)
    private String code;

    @Column(name = "description", nullable = false, length = 120)
    private String description;

    @Column(name = "reference_interest_rate", nullable = false, precision = 6, scale = 2)
    private BigDecimal referenceInterestRate;

    @Column(name = "minimum_amortization_time", nullable = false)
    private int minimumAmortizationTime;

    @Column(name = "maximum_amortization_time", nullable = false)
    private int maximumAmortizationTime;

    @Column(name = "maximum_effort_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal maximumEffortRate;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public Long getId() { return id; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public BigDecimal getReferenceInterestRate() { return referenceInterestRate; }
    public void setReferenceInterestRate(BigDecimal referenceInterestRate) { this.referenceInterestRate = referenceInterestRate; }
    public int getMinimumAmortizationTime() { return minimumAmortizationTime; }
    public void setMinimumAmortizationTime(int minimumAmortizationTime) { this.minimumAmortizationTime = minimumAmortizationTime; }
    public int getMaximumAmortizationTime() { return maximumAmortizationTime; }
    public void setMaximumAmortizationTime(int maximumAmortizationTime) { this.maximumAmortizationTime = maximumAmortizationTime; }
    public BigDecimal getMaximumEffortRate() { return maximumEffortRate; }
    public void setMaximumEffortRate(BigDecimal maximumEffortRate) { this.maximumEffortRate = maximumEffortRate; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
