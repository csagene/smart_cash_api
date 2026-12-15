package mz.co.bancosmart.approval.repository;

import mz.co.bancosmart.approval.domain.ApprovalSessionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ApprovalSessionRepository extends JpaRepository<ApprovalSessionEntity, Long> {
    Optional<ApprovalSessionEntity> findByWebToken(String webToken);
}
