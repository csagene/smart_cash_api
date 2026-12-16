package mz.co.bancosmart.credit.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import mz.co.bancosmart.common.dto.AmlKycScreenRequest;
import mz.co.bancosmart.common.dto.AmlKycScreenResult;
import mz.co.bancosmart.common.dto.ApiResponse;
import mz.co.bancosmart.common.enums.DocumentType;
import mz.co.bancosmart.common.security.RbacHelper;
import mz.co.bancosmart.credit.domain.AmlKycScreeningEntity;
import mz.co.bancosmart.credit.domain.DocumentSubmissionEntity;
import mz.co.bancosmart.credit.integration.BankEcosystemAdapter;
import mz.co.bancosmart.credit.integration.CreditIntegrationClient;
import mz.co.bancosmart.credit.repository.AmlKycScreeningRepository;
import mz.co.bancosmart.credit.repository.DocumentSubmissionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

/**
 * Controlador de Conformidade (AML/KYC) e Gestão Electrónica de Documentos (GED) do Banco Smart.
 * Alinhado à Pergunta 7 e Figura 2 do documento de esclarecimentos:
 * - Os documentos (BI, NUIT, Declarações) são encaminhados via API para o GED do Banco Smart;
 * - A plataforma guarda apenas os metadados, checksum SHA-256 e gedDocumentId (sem duplicar binários sensíveis).
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "4. GED Documental & Triagem AML/KYC", description = "Encaminhamento de BI, NUIT e Declarações para o GED do Banco Smart (zero retenção de binários) e triagem AML/KYC")
public class ComplianceAndGedController {

    private final BankEcosystemAdapter bankAdapter;
    private final DocumentSubmissionRepository docRepo;
    private final AmlKycScreeningRepository amlRepo;
    private final CreditIntegrationClient integrationClient;

    @Value("${bancosmart.security.enforce-rbac:false}")
    private boolean enforceRbac;

    @Value("${bancosmart.security.internal-key:BancoSmart-Internal-Service-Key-2026}")
    private String internalKey;

    public ComplianceAndGedController(BankEcosystemAdapter bankAdapter,
                                      DocumentSubmissionRepository docRepo,
                                      AmlKycScreeningRepository amlRepo,
                                      CreditIntegrationClient integrationClient) {
        this.bankAdapter = bankAdapter;
        this.docRepo = docRepo;
        this.amlRepo = amlRepo;
        this.integrationClient = integrationClient;
    }

    @Operation(summary = "Executar Triagem AML/KYC", description = "Consulta o motor AML/KYC do Banco Smart (PEP, listas de sanções e risco) e grava o histórico de conformidade.")
    @PostMapping("/compliance/aml-kyc/screen")
    public ResponseEntity<ApiResponse<AmlKycScreenResult>> screenAmlKyc(
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ID, required = false) String actorId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @Valid @RequestBody AmlKycScreenRequest req) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey,
                RbacHelper.ROLE_FAE, RbacHelper.ROLE_SUPPORT_AGENT, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Perfil sem permissão para triagem AML/KYC."));
        }

        AmlKycScreenResult result = bankAdapter.screenAmlKyc(req);

        AmlKycScreeningEntity entity = new AmlKycScreeningEntity();
        entity.setAmlReferenceId(result.amlReferenceId());
        entity.setApplicationId(req.applicationId());
        entity.setNuit(result.nuit());
        entity.setStatus(result.status());
        entity.setRiskLevel(result.riskLevel());
        entity.setPepFlag(result.pepFlag());
        entity.setSanctionsMatch(result.sanctionsMatch());
        entity.setNotes(result.notes());
        entity.setScreenedAt(result.screenedAt());
        amlRepo.save(entity);

        integrationClient.publishAudit(
                result.isCleared() ? "AML_KYC_APPROVED" : "AML_KYC_BLOCKED",
                actorId != null ? actorId : req.nuit(),
                role != null ? role : RbacHelper.ROLE_FAE,
                req.nuit(),
                result.amlReferenceId(),
                "Triagem AML/KYC: " + result.status() + " (Risco: " + result.riskLevel() + ")"
        );

        if (!result.isCleared()) {
            return ResponseEntity.status(403).body(ApiResponse.error("Triagem AML/KYC bloqueada: " + result.notes()));
        }
        return ResponseEntity.ok(ApiResponse.ok("Triagem AML/KYC aprovada pelo Banco Smart.", result));
    }

    @Operation(summary = "Consultar Histórico AML/KYC por NUIT", description = "Lista todas as triagens AML/KYC registadas para um NUIT (Requer ROLE_ADMIN).")
    @GetMapping("/compliance/aml-kyc/{nuit}")
    public ResponseEntity<ApiResponse<List<AmlKycScreeningEntity>>> listAmlHistory(
            @PathVariable String nuit,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas administradores podem consultar histórico AML/KYC."));
        }
        return ResponseEntity.ok(ApiResponse.ok("Histórico de triagens AML/KYC.", amlRepo.findByNuitOrderByScreenedAtDesc(nuit)));
    }

    /**
     * Recebe BI, NUIT ou Declaração de Rendimentos em multipart/form-data,
     * calcula SHA-256, encaminha directamente para o GED do Banco Smart e grava apenas os metadados.
     */
    @Operation(summary = "Enviar Documento (BI, NUIT, Declaração) ao GED do Banco Smart", description = "Calcula SHA-256, encaminha o ficheiro ao GED do banco via API e guarda apenas metadados + gedDocumentId (o binário é descartado).")
    @PostMapping(value = "/documents/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<DocumentSubmissionEntity>> uploadToGed(
            @RequestParam("applicationId") String applicationId,
            @RequestParam("nuit") String nuit,
            @RequestParam("documentType") DocumentType documentType,
            @RequestPart("file") MultipartFile file,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ID, required = false) String actorId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey) throws IOException {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey,
                RbacHelper.ROLE_FAE, RbacHelper.ROLE_SUPPORT_AGENT, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Perfil sem permissão para envio documental ao GED."));
        }
        if (file == null || file.isEmpty()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Ficheiro documental obrigatório."));
        }

        byte[] bytes = file.getBytes();
        String sha256 = sha256Hex(bytes);
        String filename = file.getOriginalFilename() != null ? file.getOriginalFilename() : documentType.name() + ".pdf";

        BankEcosystemAdapter.GedUploadResult gedResult = bankAdapter.uploadToGed(
                applicationId, nuit, documentType, filename, file.getContentType(), bytes, sha256);

        // Guarda APENAS metadados e comprovativo do GED (o binário não é persistido na plataforma)
        DocumentSubmissionEntity entity = new DocumentSubmissionEntity();
        entity.setApplicationId(applicationId);
        entity.setNuit(nuit);
        entity.setDocumentType(documentType);
        entity.setOriginalFilename(filename);
        entity.setContentType(file.getContentType());
        entity.setFileSizeBytes(bytes.length);
        entity.setSha256Checksum(sha256);
        entity.setGedDocumentId(gedResult.gedDocumentId());
        entity.setGedStatus(gedResult.status());
        entity.setUploadedBy(actorId != null ? actorId : nuit);

        DocumentSubmissionEntity saved = docRepo.save(entity);

        integrationClient.publishAudit(
                "DOCUMENT_FORWARDED_TO_GED",
                actorId != null ? actorId : nuit,
                role != null ? role : RbacHelper.ROLE_FAE,
                nuit,
                gedResult.gedDocumentId(),
                "Documento " + documentType + " encaminhado ao GED do Banco Smart (SHA-256: " + sha256.substring(0, 12) + "...)"
        );

        return ResponseEntity.ok(ApiResponse.ok(
                "Documento encaminhado com sucesso para o GED do Banco Smart (não retido localmente).", saved));
    }

    @Operation(summary = "Listar Documentos Arquivados no GED por Pedido", description = "Retorna os metadados, checksums SHA-256 e IDs do GED para um pedido de crédito.")
    @GetMapping("/documents/{applicationId}")
    public ResponseEntity<ApiResponse<List<DocumentSubmissionEntity>>> listDocumentsForApplication(
            @PathVariable String applicationId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey,
                RbacHelper.ROLE_FAE, RbacHelper.ROLE_SUPPORT_AGENT, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Perfil sem permissão para consultar documentos."));
        }
        return ResponseEntity.ok(ApiResponse.ok("Metadados de documentos arquivados no GED.",
                docRepo.findByApplicationIdOrderByUploadedAtAsc(applicationId)));
    }

    private String sha256Hex(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
