package mz.co.bancosmart.credit.domain;

import jakarta.persistence.*;
import mz.co.bancosmart.common.enums.CreditApplicationStatus;
import mz.co.bancosmart.common.enums.DisbursementChannel;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "credit_applications")
public class CreditApplicationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "application_id", nullable = false, unique = true, length = 40)
    private String applicationId;

    @Column(name = "idempotency_key", unique = true, length = 120)
    private String idempotencyKey;

    @Column(name = "nuit", nullable = false, length = 20)
    private String nuit;

    @Column(name = "operation_type", nullable = false, length = 30)
    private String operationType = "NEW_LOAN";

    @Column(name = "requested_amount_mzn", nullable = false, precision = 14, scale = 2)
    private BigDecimal requestedAmountMzn;

    @Column(name = "term_months", nullable = false)
    private int termMonths;

    @Column(name = "monthly_installment_mzn", nullable = false, precision = 14, scale = 2)
    private BigDecimal monthlyInstallmentMzn;

    @Enumerated(EnumType.STRING)
    @Column(name = "disbursement_channel", nullable = false, length = 30)
    private DisbursementChannel disbursementChannel;

    @Column(name = "destination_reference", nullable = false, length = 80)
    private String destinationReference;

    @Column(name = "agent_code", length = 32)
    private String agentCode;

    @Column(name = "mrf_reference", length = 60)
    private String mrfReference;

    @Column(name = "web_approval_token", length = 80)
    private String webApprovalToken;

    @Column(name = "requires_physical_guarantee", nullable = false)
    private boolean requiresPhysicalGuarantee;

    @Column(name = "physical_guarantee_confirmed", nullable = false)
    private boolean physicalGuaranteeConfirmed;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 40)
    private CreditApplicationStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public CreditApplicationEntity() {}

    public Long getId() { return id; }
    public String getApplicationId() { return applicationId; }
    public void setApplicationId(String applicationId) { this.applicationId = applicationId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public String getNuit() { return nuit; }
    public void setNuit(String nuit) { this.nuit = nuit; }
    public String getOperationType() { return operationType; }
    public void setOperationType(String operationType) { this.operationType = operationType; }
    public BigDecimal getRequestedAmountMzn() { return requestedAmountMzn; }
    public void setRequestedAmountMzn(BigDecimal requestedAmountMzn) { this.requestedAmountMzn = requestedAmountMzn; }
    public int getTermMonths() { return termMonths; }
    public void setTermMonths(int termMonths) { this.termMonths = termMonths; }
    public BigDecimal getMonthlyInstallmentMzn() { return monthlyInstallmentMzn; }
    public void setMonthlyInstallmentMzn(BigDecimal monthlyInstallmentMzn) { this.monthlyInstallmentMzn = monthlyInstallmentMzn; }
    public DisbursementChannel getDisbursementChannel() { return disbursementChannel; }
    public void setDisbursementChannel(DisbursementChannel disbursementChannel) { this.disbursementChannel = disbursementChannel; }
    public String getDestinationReference() { return destinationReference; }
    public void setDestinationReference(String destinationReference) { this.destinationReference = destinationReference; }
    public String getAgentCode() { return agentCode; }
    public void setAgentCode(String agentCode) { this.agentCode = agentCode; }
    public String getMrfReference() { return mrfReference; }
    public void setMrfReference(String mrfReference) { this.mrfReference = mrfReference; }
    public String getWebApprovalToken() { return webApprovalToken; }
    public void setWebApprovalToken(String webApprovalToken) { this.webApprovalToken = webApprovalToken; }
    public boolean isRequiresPhysicalGuarantee() { return requiresPhysicalGuarantee; }
    public void setRequiresPhysicalGuarantee(boolean requiresPhysicalGuarantee) { this.requiresPhysicalGuarantee = requiresPhysicalGuarantee; }
    public boolean isPhysicalGuaranteeConfirmed() { return physicalGuaranteeConfirmed; }
    public void setPhysicalGuaranteeConfirmed(boolean physicalGuaranteeConfirmed) { this.physicalGuaranteeConfirmed = physicalGuaranteeConfirmed; }
    public CreditApplicationStatus getStatus() { return status; }
    public void setStatus(CreditApplicationStatus status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
}
