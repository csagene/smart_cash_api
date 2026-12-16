package mz.co.bancosmart.disbursement.repository;

import mz.co.bancosmart.disbursement.domain.DisbursementEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DisbursementRepository extends JpaRepository<DisbursementEntity, Long> {
    Optional<DisbursementEntity> findByIdempotencyKey(String idempotencyKey);
}
