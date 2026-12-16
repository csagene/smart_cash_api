package mz.co.bancosmart.credit.integration;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import mz.co.bancosmart.common.dto.AmlKycScreenRequest;
import mz.co.bancosmart.common.dto.AmlKycScreenResult;
import mz.co.bancosmart.common.enums.DocumentType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.UUID;

@Component
public class RealBankEcosystemAdapter implements BankEcosystemAdapter {

    private static final Logger log = LoggerFactory.getLogger(RealBankEcosystemAdapter.class);

    private final RestClient gedRestClient;
    private final RestClient amlRestClient;
    private final BankEcosystemProperties props;

    public RealBankEcosystemAdapter(RestClient.Builder builder, BankEcosystemProperties props) {
        this.gedRestClient = builder.clone().baseUrl(props.getGedBaseUrl()).build();
        this.amlRestClient = builder.clone().baseUrl(props.getAmlBaseUrl()).build();
        this.props = props;
    }

    @Override
    @CircuitBreaker(name = "bankEcosystem")
    @Retry(name = "bankEcosystem")
    public AmlKycScreenResult screenAmlKyc(AmlKycScreenRequest request) {
        if (!"real".equalsIgnoreCase(props.getMode())) {
            // Regra de teste no modo mock: NUITs iniciados por "999" simulam bloqueio de sanções/AML
            boolean blocked = request.nuit() != null && request.nuit().startsWith("999");
            return new AmlKycScreenResult(
                    "AML-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(),
                    request.nuit(),
                    blocked ? "REJECTED" : "APPROVED",
                    blocked ? "HIGH" : "LOW",
                    false,
                    blocked,
                    blocked ? "Bloqueado na triagem AML/Sanções (mock)." : "Triagem AML/KYC aprovada sem alertas (mock).",
                    Instant.now()
            );
        }

        JsonNode res = amlRestClient.post()
                .uri(props.getAmlScreenPath())
                .header("X-API-Key", props.getApiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(JsonNode.class);

        String ref = text(res, "amlReferenceId", "referenceId", "id");
        String status = text(res, "status", "decision");
        String risk = text(res, "riskLevel", "risk");
        boolean pep = res != null && res.hasNonNull("pepFlag") && res.get("pepFlag").asBoolean();
        boolean sanctions = res != null && res.hasNonNull("sanctionsMatch") && res.get("sanctionsMatch").asBoolean();
        String notes = text(res, "notes", "message");

        return new AmlKycScreenResult(
                ref.isBlank() ? "AML-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase() : ref,
                request.nuit(),
                status.isBlank() ? "APPROVED" : status,
                risk.isBlank() ? "LOW" : risk,
                pep,
                sanctions,
                notes.isBlank() ? "Triagem AML/KYC processada pelo Banco Smart." : notes,
                Instant.now()
        );
    }

    @Override
    @CircuitBreaker(name = "bankEcosystem")
    @Retry(name = "bankEcosystem")
    public GedUploadResult uploadToGed(String applicationId, String nuit, DocumentType documentType,
                                       String filename, String contentType, byte[] contentBytes, String sha256Checksum) {
        if (!"real".equalsIgnoreCase(props.getMode())) {
            String gedId = "GED-" + documentType.name() + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
            log.info("Documento {} ({} bytes, SHA-256 {}) encaminhado ao GED (mock) com ID {}",
                    documentType, contentBytes.length, sha256Checksum.substring(0, 12), gedId);
            return new GedUploadResult(gedId, "ARCHIVED_IN_GED");
        }

        String safeFilename = (filename == null || filename.isBlank()) ? documentType.name().toLowerCase() + ".pdf" : filename;
        ByteArrayResource resource = new ByteArrayResource(contentBytes) {
            @Override
            public String getFilename() {
                return safeFilename;
            }
        };

        HttpHeaders fileHeaders = new HttpHeaders();
        fileHeaders.setContentType(contentType != null && !contentType.isBlank()
                ? MediaType.parseMediaType(contentType)
                : MediaType.APPLICATION_OCTET_STREAM);

        MultiValueMap<String, Object> multipart = new LinkedMultiValueMap<>();
        multipart.add("file", new HttpEntity<>(resource, fileHeaders));
        multipart.add("applicationId", applicationId);
        multipart.add("nuit", nuit);
        multipart.add("documentType", documentType.name());
        multipart.add("sha256Checksum", sha256Checksum);

        JsonNode res = gedRestClient.post()
                .uri(props.getGedUploadPath())
                .header("X-API-Key", props.getApiKey())
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(multipart)
                .retrieve()
                .body(JsonNode.class);

        String gedId = text(res, "gedDocumentId", "documentId", "id");
        String status = text(res, "status");
        return new GedUploadResult(
                gedId.isBlank() ? "GED-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase() : gedId,
                status.isBlank() ? "ARCHIVED_IN_GED" : status
        );
    }

    private String text(JsonNode node, String... keys) {
        if (node == null || !node.isObject()) return "";
        for (String k : keys) {
            if (node.hasNonNull(k) && !node.get(k).asText().isBlank()) {
                return node.get(k).asText();
            }
        }
        return "";
    }
}
