package mz.co.bancosmart.credit.repository;

import mz.co.bancosmart.credit.domain.CreditTypeEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CreditTypeRepository extends JpaRepository<CreditTypeEntity, Long> {
    Optional<CreditTypeEntity> findByCodeIgnoreCase(String code);
    List<CreditTypeEntity> findByActiveTrueOrderByIdAsc();
    List<CreditTypeEntity> findAllByOrderByIdAsc();
}
