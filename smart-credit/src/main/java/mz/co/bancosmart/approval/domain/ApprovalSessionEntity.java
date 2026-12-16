package mz.co.bancosmart.approval.domain;

import jakarta.persistence.*;
import mz.co.bancosmart.common.enums.CreditApplicationStatus;

import java.time.Instant;

@Entity
@Table(name = "approval_sessions")
public class ApprovalSessionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "web_token", nullable = false, unique = true, length = 80)
    private String webToken;

    @Column(name = "application_id", nullable = false, length = 40)
    private String applicationId;

    @Column(name = "fae_nuit", nullable = false, length = 20)
    private String faeNuit;

    @Column(name = "biometric_verified", nullable = false)
    private boolean biometricVerified;

    @Column(name = "requested_decision", length = 20)
    private String requestedDecision;

    @Column(name = "otp_code", length = 10)
    private String otpCode;

    @Column(name = "otp_attempts", nullable = false)
    private int otpAttempts;

    @Enumerated(EnumType.STRING)
    @Column(name = "final_status", nullable = false, length = 40)
    private CreditApplicationStatus finalStatus = CreditApplicationStatus.AWAITING_FAE_WEB_APPROVAL;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public ApprovalSessionEntity() {}

    public String getWebToken() { return webToken; }
    public void setWebToken(String webToken) { this.webToken = webToken; }
    public String getApplicationId() { return applicationId; }
    public void setApplicationId(String applicationId) { this.applicationId = applicationId; }
    public String getFaeNuit() { return faeNuit; }
    public void setFaeNuit(String faeNuit) { this.faeNuit = faeNuit; }
    public boolean isBiometricVerified() { return biometricVerified; }
    public void setBiometricVerified(boolean biometricVerified) { this.biometricVerified = biometricVerified; }
    public String getRequestedDecision() { return requestedDecision; }
    public void setRequestedDecision(String requestedDecision) { this.requestedDecision = requestedDecision; }
    public String getOtpCode() { return otpCode; }
    public void setOtpCode(String otpCode) { this.otpCode = otpCode; }
    public int getOtpAttempts() { return otpAttempts; }
    public void setOtpAttempts(int otpAttempts) { this.otpAttempts = otpAttempts; }
    public CreditApplicationStatus getFinalStatus() { return finalStatus; }
    public void setFinalStatus(CreditApplicationStatus finalStatus) { this.finalStatus = finalStatus; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
