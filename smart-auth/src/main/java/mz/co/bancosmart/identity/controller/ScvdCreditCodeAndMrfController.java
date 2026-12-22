package mz.co.bancosmart.identity.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import mz.co.bancosmart.common.dto.ApiResponse;
import mz.co.bancosmart.common.dto.MrfConformanceUpdateRequest;
import mz.co.bancosmart.common.dto.MrfFixationFileDetailDto;
import mz.co.bancosmart.common.dto.ScadTokenGenerateRequest;
import mz.co.bancosmart.common.dto.ScadTokenGenerateResponse;
import mz.co.bancosmart.common.dto.ScadTokenQueryResponse;
import mz.co.bancosmart.common.dto.ScadTokenRequest;
import mz.co.bancosmart.identity.adapter.CedsifGatewayAdapter;
import mz.co.bancosmart.identity.config.ScvdProperties;
import mz.co.bancosmart.identity.messaging.IdentityAuditPublisher;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Controlador dedicado aos serviços oficiais do Guia Técnico de Integração SCVD:
 * - Código de Crédito SCAD (Generate / Query / Validate com rendimentoMensal MEX)
 * - Pedidos de Fixação Pendentes e Aprovação/Rejeição de Conformidade no MRF
 */
@RestController
@CrossOrigin(origins = "*")
@RequestMapping("/api/v1/identity")
@Tag(name = "1B. Código de Crédito (SCAD) & Conformidade MRF", description = "Geração, consulta e validação de códigos de crédito SCAD e aprovação de conformidade MRF via SCVD")
public class ScvdCreditCodeAndMrfController {

    private final CedsifGatewayAdapter cedsifAdapter;
    private final IdentityAuditPublisher auditPublisher;
    private final ScvdProperties scvdProperties;

    public ScvdCreditCodeAndMrfController(CedsifGatewayAdapter cedsifAdapter,
                                          IdentityAuditPublisher auditPublisher,
                                          ScvdProperties scvdProperties) {
        this.cedsifAdapter = cedsifAdapter;
        this.auditPublisher = auditPublisher;
        this.scvdProperties = scvdProperties;
    }

    @Operation(summary = "Gerar Código de Crédito (SCAD)",
            description = "Chama POST /pews/scad/tokens/generate no SCVD para gerar e enviar um código de crédito de uso único (SMS/email) ao FAE.")
    @PostMapping("/credit-codes/generate")
    public ResponseEntity<ApiResponse<ScadTokenGenerateResponse>> generateCreditCode(
            @Valid @RequestBody ScadTokenGenerateRequest request) {
        ScadTokenGenerateResponse res = cedsifAdapter.generateCreditCode(request);
        auditPublisher.publish("SCAD_CREDIT_CODE_GENERATED", request.nuit(), "ROLE_FAE", request.nuit(),
                "Código de crédito gerado via SCVD/SCAD (shareMyInfo=" + request.resolvedShareMyInfo() + ").");
        return ResponseEntity.ok(ApiResponse.ok("Código de crédito gerado e enviado ao FAE.", res));
    }

    @Operation(summary = "Consultar Partilha de Dados do Código de Crédito (Query — Uso Único)",
            description = "Chama POST /pews/scad/tokens/query no SCVD. Devolve dados do FAE e rendimentoMensal (MEX) se shareMyInfo=true.")
    @PostMapping("/credit-codes/query")
    public ResponseEntity<ApiResponse<ScadTokenQueryResponse>> queryCreditCode(
            @Valid @RequestBody ScadTokenRequest request) {
        ScadTokenQueryResponse res = cedsifAdapter.queryCreditCode(request.token());
        auditPublisher.publish("SCAD_CREDIT_CODE_QUERIED", res.nuit(), "ROLE_FAE", res.nuit(),
                "Consulta única de partilha de dados efectuada via SCVD/SCAD.");
        return ResponseEntity.ok(ApiResponse.ok("Consulta de código de crédito efectuada com sucesso.", res));
    }

    @Operation(summary = "Validar e Consumir Código de Crédito (Validate — Uso Único)",
            description = "Chama POST /pews/scad/tokens/validate no SCVD. Valida e consome definitivamente o código de crédito, devolvendo dados do FAE e rendimentoMensal.")
    @PostMapping("/credit-codes/validate")
    public ResponseEntity<ApiResponse<ScadTokenQueryResponse>> validateCreditCode(
            @Valid @RequestBody ScadTokenRequest request) {
        ScadTokenQueryResponse res = cedsifAdapter.validateCreditCode(request.token());
        auditPublisher.publish("SCAD_CREDIT_CODE_VALIDATED", res.nuit(), "ROLE_FAE", res.nuit(),
                "Código de crédito validado e consumido via SCVD/SCAD.");
        return ResponseEntity.ok(ApiResponse.ok("Código de crédito validado e consumido com sucesso.", res));
    }

    @Operation(summary = "Consultar Pedidos de Fixação por NUIT (usando bankCode configurado, ex.: 527)",
            description = "Chama GET /pews/mrfpublicemployee/fetchFixationFileDetailConformanceByNuitAndBankCode/{nuit}/{bankCode} no SCVD. Use ?onlyPending=true para filtrar apenas PENDING_CONFORMANCE.")
    @GetMapping("/mrf/pending-conformance/{nuit}")
    public ResponseEntity<ApiResponse<List<MrfFixationFileDetailDto>>> fetchPendingConformance(
            @PathVariable String nuit,
            @RequestParam(required = false) String bankCode,
            @RequestParam(defaultValue = "false") boolean onlyPending) {
        if (!scvdProperties.isMrfEnabled()) {
            return ResponseEntity.ok(ApiResponse.ok(
                    "Consulta MRF desactivada (SCVD_MRF_ENABLED=false).", List.of()));
        }
        List<MrfFixationFileDetailDto> list = cedsifAdapter.fetchConformanceByNuitAndBankCode(nuit, bankCode);
        if (onlyPending) {
            list = list.stream()
                    .filter(d -> "PENDING_CONFORMANCE".equalsIgnoreCase(d.conformanceStatusSCVD()))
                    .toList();
        }
        return ResponseEntity.ok(ApiResponse.ok("Pedidos de fixação obtidos do MRF/SCVD.", list));
    }

    @Operation(summary = "Consultar Pedidos de Fixação por NUIT e Código do Banco (MRF/SCVD)",
            description = "Chama directamente GET /pews/mrfpublicemployee/fetchFixationFileDetailConformanceByNuitAndBankCode/{nuit}/{bankCode} no SCVD.")
    @GetMapping("/mrf/conformance/{nuit}/{bankCode}")
    public ResponseEntity<ApiResponse<List<MrfFixationFileDetailDto>>> fetchConformanceByNuitAndBank(
            @PathVariable String nuit,
            @PathVariable String bankCode,
            @RequestParam(defaultValue = "false") boolean onlyPending) {
        if (!scvdProperties.isMrfEnabled()) {
            return ResponseEntity.ok(ApiResponse.ok(
                    "Consulta MRF desactivada (SCVD_MRF_ENABLED=false).", List.of()));
        }
        List<MrfFixationFileDetailDto> list = cedsifAdapter.fetchConformanceByNuitAndBankCode(nuit, bankCode);
        if (onlyPending) {
            list = list.stream()
                    .filter(d -> "PENDING_CONFORMANCE".equalsIgnoreCase(d.conformanceStatusSCVD()))
                    .toList();
        }
        return ResponseEntity.ok(ApiResponse.ok("Pedidos de fixação obtidos do MRF/SCVD (banco " + bankCode + ").", list));
    }

    @Operation(summary = "Aprovar/Rejeitar Conformidade de Pedidos de Fixação (MRF)",
            description = "Chama POST /pews/mrfpublicemployee/updateFixationFileDetailWithApprovedConformance no SCVD enviando scvdFixationFileDetailDTOs.")
    @PostMapping("/mrf/approve-conformance")
    public ResponseEntity<ApiResponse<Map<String, Object>>> updateConformance(
            @Valid @RequestBody MrfConformanceUpdateRequest request) {
        Map<String, Object> result = cedsifAdapter.updateFixationConformance(request);
        String firstNuit = request.scvdFixationFileDetailDTOs().get(0).employeeNuit();
        auditPublisher.publish("MRF_CONFORMANCE_UPDATED", firstNuit, "ROLE_FAE", firstNuit,
                "Conformidade MRF enviada para " + request.scvdFixationFileDetailDTOs().size() + " pedido(s).");
        return ResponseEntity.ok(ApiResponse.ok("Conformidade de fixação actualizada no MRF com sucesso.", result));
    }
}
