package mz.co.bancosmart.credit.repository;

import mz.co.bancosmart.credit.domain.RateParameterEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RateParameterRepository extends JpaRepository<RateParameterEntity, Long> {
    Optional<RateParameterEntity> findByProductCode(String productCode);
}
