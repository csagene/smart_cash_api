package mz.co.bancosmart.agent.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "support_agents")
public class SupportAgentEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "agent_code", nullable = false, unique = true, length = 32)
    private String agentCode;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    @Column(name = "nuit", nullable = false, length = 20)
    private String nuit;

    @Column(name = "province", nullable = false, length = 80)
    private String province;

    @Column(name = "authorized_device_id", nullable = false, length = 120)
    private String authorizedDeviceId;

    @Column(name = "contract_end_date", nullable = false)
    private LocalDate contractEndDate;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public SupportAgentEntity() {}

    public SupportAgentEntity(String agentCode, String fullName, String nuit, String province,
                              String authorizedDeviceId, LocalDate contractEndDate) {
        this.agentCode = agentCode;
        this.fullName = fullName;
        this.nuit = nuit;
        this.province = province;
        this.authorizedDeviceId = authorizedDeviceId;
        this.contractEndDate = contractEndDate;
        this.active = true;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getAgentCode() { return agentCode; }
    public String getFullName() { return fullName; }
    public String getNuit() { return nuit; }
    public String getProvince() { return province; }
    public String getAuthorizedDeviceId() { return authorizedDeviceId; }
    public LocalDate getContractEndDate() { return contractEndDate; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Instant getCreatedAt() { return createdAt; }
}
