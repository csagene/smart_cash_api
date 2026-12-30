package mz.co.bancosmart.credit.repository;

import mz.co.bancosmart.credit.domain.FixationPollHistoryEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FixationPollHistoryRepository extends JpaRepository<FixationPollHistoryEntity, Long> {
    List<FixationPollHistoryEntity> findByApplicationIdOrderByPolledAtDesc(String applicationId);
}
