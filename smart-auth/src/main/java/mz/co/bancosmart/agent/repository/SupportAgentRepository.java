package mz.co.bancosmart.agent.repository;

import mz.co.bancosmart.agent.domain.SupportAgentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SupportAgentRepository extends JpaRepository<SupportAgentEntity, Long> {
    Optional<SupportAgentEntity> findByAgentCode(String agentCode);
}
