package mz.co.bancosmart.credit.repository;

import mz.co.bancosmart.credit.domain.CreditProductEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CreditProductRepository extends JpaRepository<CreditProductEntity, Long> {
    Optional<CreditProductEntity> findByCodeIgnoreCase(String code);
    List<CreditProductEntity> findByActiveTrueOrderByIdAsc();
    List<CreditProductEntity> findAllByOrderByIdAsc();
    List<CreditProductEntity> findByCreditType_IdAndActiveTrueOrderByInterestRateAsc(Long creditTypeId);
    List<CreditProductEntity> findByCreditType_IdAndActiveTrueAndMaximumPaymentPeriodGreaterThanEqualOrderByInterestRateAsc(
            Long creditTypeId, int termMonths);
}
