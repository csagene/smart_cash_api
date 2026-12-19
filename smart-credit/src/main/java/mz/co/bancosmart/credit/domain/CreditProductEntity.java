package mz.co.bancosmart.credit.domain;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Produto de Crédito parametrizável do Banco Smart (actuador único).
 * Adaptado do modelo CREDIT do SNCB, sem multi-instituição financeira,
 * acrescentando encargos bancários (seguro, imposto de selo, comissão de abertura e limiar de garantia).
 */
@Entity
@Table(name = "credit_products")
public class CreditProductEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "code", nullable = false, unique = true, length = 50)
    private String code;

    @Column(name = "description", nullable = false, length = 150)
    private String description;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "credit_type_id", nullable = false)
    private CreditTypeEntity creditType;

    @Column(name = "interest_rate", nullable = false, precision = 6, scale = 2)
    private BigDecimal interestRate;

    @Column(name = "minimum_principal", nullable = false, precision = 14, scale = 2)
    private BigDecimal minimumPrincipal;

    @Column(name = "maximum_principal", nullable = false, precision = 14, scale = 2)
    private BigDecimal maximumPrincipal;

    @Column(name = "minimum_payment_period", nullable = false)
    private int minimumPaymentPeriod;

    @Column(name = "maximum_payment_period", nullable = false)
    private int maximumPaymentPeriod;

    @Column(name = "insurance_percent", nullable = false, precision = 6, scale = 2)
    private BigDecimal insurancePercent = new BigDecimal("1.50");

    @Column(name = "stamp_duty_percent", nullable = false, precision = 6, scale = 2)
    private BigDecimal stampDutyPercent = new BigDecimal("0.50");

    @Column(name = "processing_fee_percent", nullable = false, precision = 6, scale = 2)
    private BigDecimal processingFeePercent = new BigDecimal("1.00");

    @Column(name = "physical_guarantee_threshold", nullable = false, precision = 14, scale = 2)
    private BigDecimal physicalGuaranteeThreshold = new BigDecimal("750000.00");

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
    public CreditTypeEntity getCreditType() { return creditType; }
    public void setCreditType(CreditTypeEntity creditType) { this.creditType = creditType; }
    public BigDecimal getInterestRate() { return interestRate; }
    public void setInterestRate(BigDecimal interestRate) { this.interestRate = interestRate; }
    public BigDecimal getMinimumPrincipal() { return minimumPrincipal; }
    public void setMinimumPrincipal(BigDecimal minimumPrincipal) { this.minimumPrincipal = minimumPrincipal; }
    public BigDecimal getMaximumPrincipal() { return maximumPrincipal; }
    public void setMaximumPrincipal(BigDecimal maximumPrincipal) { this.maximumPrincipal = maximumPrincipal; }
    public int getMinimumPaymentPeriod() { return minimumPaymentPeriod; }
    public void setMinimumPaymentPeriod(int minimumPaymentPeriod) { this.minimumPaymentPeriod = minimumPaymentPeriod; }
    public int getMaximumPaymentPeriod() { return maximumPaymentPeriod; }
    public void setMaximumPaymentPeriod(int maximumPaymentPeriod) { this.maximumPaymentPeriod = maximumPaymentPeriod; }
    public BigDecimal getInsurancePercent() { return insurancePercent; }
    public void setInsurancePercent(BigDecimal insurancePercent) { this.insurancePercent = insurancePercent; }
    public BigDecimal getStampDutyPercent() { return stampDutyPercent; }
    public void setStampDutyPercent(BigDecimal stampDutyPercent) { this.stampDutyPercent = stampDutyPercent; }
    public BigDecimal getProcessingFeePercent() { return processingFeePercent; }
    public void setProcessingFeePercent(BigDecimal processingFeePercent) { this.processingFeePercent = processingFeePercent; }
    public BigDecimal getPhysicalGuaranteeThreshold() { return physicalGuaranteeThreshold; }
    public void setPhysicalGuaranteeThreshold(BigDecimal physicalGuaranteeThreshold) { this.physicalGuaranteeThreshold = physicalGuaranteeThreshold; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
