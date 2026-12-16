package mz.co.bancosmart.audit.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "audit_logs")
public class AuditLogEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sequence_num", nullable = false, unique = true)
    private long sequenceNum;

    @Column(name = "previous_hash", nullable = false, length = 64)
    private String previousHash;

    @Column(name = "entry_hash", nullable = false, unique = true, length = 64)
    private String entryHash;

    @Column(name = "service_name", nullable = false, length = 60)
    private String serviceName;

    @Column(name = "action", nullable = false, length = 80)
    private String action;

    @Column(name = "actor_id", nullable = false, length = 60)
    private String actorId;

    @Column(name = "actor_role", length = 40)
    private String actorRole;

    @Column(name = "nuit", length = 20)
    private String nuit;

    @Column(name = "reference_id", length = 60)
    private String referenceId;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "device_fingerprint", length = 120)
    private String deviceFingerprint;

    @Column(name = "summary", length = 500)
    private String summary;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    public AuditLogEntity() {}

    public long getSequenceNum() { return sequenceNum; }
    public void setSequenceNum(long sequenceNum) { this.sequenceNum = sequenceNum; }
    public String getPreviousHash() { return previousHash; }
    public void setPreviousHash(String previousHash) { this.previousHash = previousHash; }
    public String getEntryHash() { return entryHash; }
    public void setEntryHash(String entryHash) { this.entryHash = entryHash; }
    public String getServiceName() { return serviceName; }
    public void setServiceName(String serviceName) { this.serviceName = serviceName; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getActorId() { return actorId; }
    public void setActorId(String actorId) { this.actorId = actorId; }
    public String getActorRole() { return actorRole; }
    public void setActorRole(String actorRole) { this.actorRole = actorRole; }
    public String getNuit() { return nuit; }
    public void setNuit(String nuit) { this.nuit = nuit; }
    public String getReferenceId() { return referenceId; }
    public void setReferenceId(String referenceId) { this.referenceId = referenceId; }
    public String getIpAddress() { return ipAddress; }
    public void setIpAddress(String ipAddress) { this.ipAddress = ipAddress; }
    public String getDeviceFingerprint() { return deviceFingerprint; }
    public void setDeviceFingerprint(String deviceFingerprint) { this.deviceFingerprint = deviceFingerprint; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public Instant getRecordedAt() { return recordedAt; }
    public void setRecordedAt(Instant recordedAt) { this.recordedAt = recordedAt; }
}
