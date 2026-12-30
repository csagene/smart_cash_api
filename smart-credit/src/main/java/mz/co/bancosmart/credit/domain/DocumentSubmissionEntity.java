package mz.co.bancosmart.credit.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import mz.co.bancosmart.common.enums.DocumentType;

import java.time.Instant;

/**
 * Guarda APENAS os metadados e o comprovativo SHA-256 + ID do GED.
 * O binário original do documento (BI, NUIT, Declaração) é encaminhado directamente
 * para o GED do Banco Smart e descartado da plataforma (zero duplicação de dados sensíveis).
 */
@Entity
@Table(name = "document_submissions")
public class DocumentSubmissionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "application_id", nullable = false, length = 40)
    private String applicationId;

    @Column(nullable = false, length = 20)
    private String nuit;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 40)
    private DocumentType documentType;

    @Column(name = "original_filename", nullable = false)
    private String originalFilename;

    @Column(name = "content_type", length = 100)
    private String contentType;

    @Column(name = "file_size_bytes", nullable = false)
    private long fileSizeBytes;

    @Column(name = "sha256_checksum", nullable = false, length = 64)
    private String sha256Checksum;

    @Column(name = "ged_document_id", nullable = false, length = 80)
    private String gedDocumentId;

    @Column(name = "ged_status", nullable = false, length = 30)
    private String gedStatus;

    @Column(name = "uploaded_by", length = 60)
    private String uploadedBy;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt = Instant.now();

    @JsonIgnore
    @Column(name = "file_content", columnDefinition = "BYTEA")
    private byte[] fileContent;

    public Long getId() { return id; }
    public String getApplicationId() { return applicationId; }
    public void setApplicationId(String applicationId) { this.applicationId = applicationId; }
    public String getNuit() { return nuit; }
    public void setNuit(String nuit) { this.nuit = nuit; }
    public DocumentType getDocumentType() { return documentType; }
    public void setDocumentType(DocumentType documentType) { this.documentType = documentType; }
    public String getOriginalFilename() { return originalFilename; }
    public void setOriginalFilename(String originalFilename) { this.originalFilename = originalFilename; }
    public String getContentType() { return contentType; }
    public void setContentType(String contentType) { this.contentType = contentType; }
    public long getFileSizeBytes() { return fileSizeBytes; }
    public void setFileSizeBytes(long fileSizeBytes) { this.fileSizeBytes = fileSizeBytes; }
    public String getSha256Checksum() { return sha256Checksum; }
    public void setSha256Checksum(String sha256Checksum) { this.sha256Checksum = sha256Checksum; }
    public String getGedDocumentId() { return gedDocumentId; }
    public void setGedDocumentId(String gedDocumentId) { this.gedDocumentId = gedDocumentId; }
    public String getGedStatus() { return gedStatus; }
    public void setGedStatus(String gedStatus) { this.gedStatus = gedStatus; }
    public String getUploadedBy() { return uploadedBy; }
    public void setUploadedBy(String uploadedBy) { this.uploadedBy = uploadedBy; }
    public Instant getUploadedAt() { return uploadedAt; }
    public void setUploadedAt(Instant uploadedAt) { this.uploadedAt = uploadedAt; }
    public byte[] getFileContent() { return fileContent; }
    public void setFileContent(byte[] fileContent) { this.fileContent = fileContent; }
}
