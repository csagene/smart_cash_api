package mz.co.bancosmart.credit.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "rate_parameters")
public class RateParameterEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "product_code", nullable = false, unique = true, length = 40)
    private String productCode;

    @Column(name = "annual_rate_percent", nullable = false, precision = 6, scale = 2)
    private BigDecimal annualRatePercent;

    @Column(name = "insurance_percent", nullable = false, precision = 6, scale = 2)
    private BigDecimal insurancePercent;

    @Column(name = "stamp_duty_percent", nullable = false, precision = 6, scale = 2)
    private BigDecimal stampDutyPercent;

    @Column(name = "physical_guarantee_threshold", nullable = false, precision = 14, scale = 2)
    private BigDecimal physicalGuaranteeThreshold;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public RateParameterEntity() {}

    public String getProductCode() { return productCode; }
    public BigDecimal getAnnualRatePercent() { return annualRatePercent; }
    public void setAnnualRatePercent(BigDecimal annualRatePercent) { this.annualRatePercent = annualRatePercent; }
    public BigDecimal getInsurancePercent() { return insurancePercent; }
    public void setInsurancePercent(BigDecimal insurancePercent) { this.insurancePercent = insurancePercent; }
    public BigDecimal getStampDutyPercent() { return stampDutyPercent; }
    public void setStampDutyPercent(BigDecimal stampDutyPercent) { this.stampDutyPercent = stampDutyPercent; }
    public BigDecimal getPhysicalGuaranteeThreshold() { return physicalGuaranteeThreshold; }
    public void setPhysicalGuaranteeThreshold(BigDecimal physicalGuaranteeThreshold) { this.physicalGuaranteeThreshold = physicalGuaranteeThreshold; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
