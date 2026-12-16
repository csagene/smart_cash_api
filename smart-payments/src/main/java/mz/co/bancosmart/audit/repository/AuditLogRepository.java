package mz.co.bancosmart.audit.repository;

import mz.co.bancosmart.audit.domain.AuditLogEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AuditLogRepository extends JpaRepository<AuditLogEntity, Long> {
    Optional<AuditLogEntity> findTopByOrderBySequenceNumDesc();
    List<AuditLogEntity> findAllByOrderBySequenceNumAsc();
}
