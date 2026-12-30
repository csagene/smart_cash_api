package mz.co.bancosmart.credit.repository;

import mz.co.bancosmart.common.enums.CreditApplicationStatus;
import mz.co.bancosmart.credit.domain.CreditApplicationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CreditApplicationRepository extends JpaRepository<CreditApplicationEntity, Long> {
    Optional<CreditApplicationEntity> findByApplicationId(String applicationId);
    Optional<CreditApplicationEntity> findByIdempotencyKey(String idempotencyKey);
    List<CreditApplicationEntity> findByStatusOrderByCreatedAtDesc(CreditApplicationStatus status);
    List<CreditApplicationEntity> findAllByOrderByCreatedAtDesc();
    List<CreditApplicationEntity> findByFixationGatewayStatusAndGatewayBusinessCodeIsNotNull(String fixationGatewayStatus);
}
