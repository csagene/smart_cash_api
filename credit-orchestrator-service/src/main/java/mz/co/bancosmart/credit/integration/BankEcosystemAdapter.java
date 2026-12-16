package mz.co.bancosmart.credit.integration;

import mz.co.bancosmart.common.dto.AmlKycScreenRequest;
import mz.co.bancosmart.common.dto.AmlKycScreenResult;
import mz.co.bancosmart.common.enums.DocumentType;

/**
 * Conector para o ecossistema interno do Banco Smart (via VPN IPsec / mTLS):
 * - GED (Gestão Electrónica de Documentos): encaminhamento directo de BI, NUIT e declarações
 * - AML/KYC: triagem anti-branqueamento de capitais, PEP e listas de sanções
 */
public interface BankEcosystemAdapter {

    AmlKycScreenResult screenAmlKyc(AmlKycScreenRequest request);

    GedUploadResult uploadToGed(String applicationId, String nuit, DocumentType documentType,
                                String filename, String contentType, byte[] contentBytes, String sha256Checksum);

    record GedUploadResult(String gedDocumentId, String status) {}
}
