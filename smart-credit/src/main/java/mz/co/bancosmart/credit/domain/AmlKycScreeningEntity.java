package mz.co.bancosmart.credit.domain;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "aml_kyc_screenings")
public class AmlKycScreeningEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "aml_reference_id", nullable = false, unique = true, length = 60)
    private String amlReferenceId;

    @Column(name = "application_id", length = 40)
    private String applicationId;

    @Column(nullable = false, length = 20)
    private String nuit;

    @Column(nullable = false, length = 30)
    private String status;

    @Column(name = "risk_level", nullable = false, length = 20)
    private String riskLevel;

    @Column(name = "pep_flag", nullable = false)
    private boolean pepFlag;

    @Column(name = "sanctions_match", nullable = false)
    private boolean sanctionsMatch;

    @Column(length = 255)
    private String notes;

    @Column(name = "screened_at", nullable = false)
    private Instant screenedAt = Instant.now();

    public Long getId() { return id; }
    public String getAmlReferenceId() { return amlReferenceId; }
    public void setAmlReferenceId(String amlReferenceId) { this.amlReferenceId = amlReferenceId; }
    public String getApplicationId() { return applicationId; }
    public void setApplicationId(String applicationId) { this.applicationId = applicationId; }
    public String getNuit() { return nuit; }
    public void setNuit(String nuit) { this.nuit = nuit; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getRiskLevel() { return riskLevel; }
    public void setRiskLevel(String riskLevel) { this.riskLevel = riskLevel; }
    public boolean isPepFlag() { return pepFlag; }
    public void setPepFlag(boolean pepFlag) { this.pepFlag = pepFlag; }
    public boolean isSanctionsMatch() { return sanctionsMatch; }
    public void setSanctionsMatch(boolean sanctionsMatch) { this.sanctionsMatch = sanctionsMatch; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public Instant getScreenedAt() { return screenedAt; }
    public void setScreenedAt(Instant screenedAt) { this.screenedAt = screenedAt; }
}
