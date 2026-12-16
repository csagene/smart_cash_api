package mz.co.bancosmart.credit.repository;

import mz.co.bancosmart.credit.domain.DocumentSubmissionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DocumentSubmissionRepository extends JpaRepository<DocumentSubmissionEntity, Long> {
    List<DocumentSubmissionEntity> findByApplicationIdOrderByUploadedAtAsc(String applicationId);
    List<DocumentSubmissionEntity> findByNuitOrderByUploadedAtDesc(String nuit);
}
