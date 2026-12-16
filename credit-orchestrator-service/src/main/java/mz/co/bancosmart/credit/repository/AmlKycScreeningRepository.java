package mz.co.bancosmart.credit.repository;

import mz.co.bancosmart.credit.domain.AmlKycScreeningEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AmlKycScreeningRepository extends JpaRepository<AmlKycScreeningEntity, Long> {
    List<AmlKycScreeningEntity> findByNuitOrderByScreenedAtDesc(String nuit);
}
