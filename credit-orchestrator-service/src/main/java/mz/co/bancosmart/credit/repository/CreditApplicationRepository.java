package mz.co.bancosmart.credit.repository;

import mz.co.bancosmart.credit.domain.CreditApplicationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CreditApplicationRepository extends JpaRepository<CreditApplicationEntity, Long> {
    Optional<CreditApplicationEntity> findByApplicationId(String applicationId);
    Optional<CreditApplicationEntity> findByIdempotencyKey(String idempotencyKey);
}
