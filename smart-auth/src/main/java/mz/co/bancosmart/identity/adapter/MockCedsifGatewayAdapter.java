package mz.co.bancosmart.identity.adapter;

import mz.co.bancosmart.common.dto.EmployeeAssignmentDto;
import mz.co.bancosmart.common.dto.MrfConformanceUpdateRequest;
import mz.co.bancosmart.common.dto.MrfFixationFileDetailDto;
import mz.co.bancosmart.common.dto.ScadTokenGenerateRequest;
import mz.co.bancosmart.common.dto.ScadTokenGenerateResponse;
import mz.co.bancosmart.common.dto.ScadTokenQueryResponse;
import mz.co.bancosmart.common.dto.ScvdFixationDecisionRequest;
import mz.co.bancosmart.common.dto.ScvdFixationOrderDto;
import mz.co.bancosmart.common.dto.ScvdFixationSubmitRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Implementação Mock offline/testes para o SCVD/SCAD/SNGRH/MEX/MRF (activa quando bancosmart.scvd.mode=mock).
 * Reproduz fielmente todas as regras da Secção 4 e Secção 5 do Guia Técnico de Integração SCVD.
 */
@Component
@ConditionalOnProperty(name = "bancosmart.scvd.mode", havingValue = "mock")
public class MockCedsifGatewayAdapter implements CedsifGatewayAdapter {

    private static final class MockCreditToken {
        final String token;
        final String nuit;
        final String organicCode;
        final String scope;
        final String contact;
        final boolean shareMyInfo;
        boolean queried;
        boolean consumed;

        MockCreditToken(String token, String nuit, String organicCode, String scope, String contact, boolean shareMyInfo) {
            this.token = token;
            this.nuit = nuit;
            this.organicCode = organicCode;
            this.scope = scope;
            this.contact = contact;
            this.shareMyInfo = shareMyInfo;
        }
    }

    private final InMemoryScvdFixationStore fixationStore = new InMemoryScvdFixationStore();
    private final Map<String, MockCreditToken> creditTokens = new ConcurrentHashMap<>();
    private final Map<String, List<MrfFixationFileDetailDto>> mrfPendingByNuit = new ConcurrentHashMap<>();

    @Override
    public PublicEmployeeResult findPublicEmployeeByNuit(String nuit) {
        if (nuit == null || nuit.isBlank() || "000000000".equals(nuit)) {
            return new PublicEmployeeResult(false, false, nuit, "", "",
                    BigDecimal.ZERO, BigDecimal.ZERO, Map.of());
        }
        return new PublicEmployeeResult(
                true,
                true,
                nuit,
                "Carlos Alberto Matusse",
                "Ministério da Educação e Desenvolvimento Humano",
                new BigDecimal("42500.00"),
                new BigDecimal("14025.00"),
                Map.of("nuit", nuit, "rendimentoMensal", new BigDecimal("42500.00"), "source", "SCVD_MOCK")
        );
    }

    @Override
    public ScvdBiometricResult validateBiometricsWithScvd(String nuit, byte[] imageBytes, String filename) {
        if (imageBytes == null || imageBytes.length == 0) {
            return new ScvdBiometricResult(false, 0.0, "Imagem facial ausente.", Map.of());
        }
        return new ScvdBiometricResult(
                true,
                98.6,
                "Validação biométrica confirmada pelo SCVD (mock).",
                Map.of("valid", true, "nuit", nuit, "score", 98.6)
        );
    }

    @Override
    public ScadTokenGenerateResponse generateCreditCode(ScadTokenGenerateRequest request) {
        String code = "credsmart-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        MockCreditToken tokenObj = new MockCreditToken(
                code,
                request.nuit(),
                request.organico(),
                request.resolvedEscopo(),
                request.numeroTelefone(),
                request.resolvedShareMyInfo()
        );
        creditTokens.put(code, tokenObj);
        return new ScadTokenGenerateResponse(
                code,
                request.nuit(),
                "The token was successfully sent via SMS to contact " + request.numeroTelefone()
        );
    }

    @Override
    public ScadTokenQueryResponse queryCreditCode(String token) {
        MockCreditToken stored = creditTokens.get(token);
        if (stored == null || stored.consumed) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "TOKEN_INVALID — Código de crédito inválido, expirado ou já consumido.");
        }
        if (!stored.shareMyInfo) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "SHARE_NOT_AUTHORIZED — O FAE não autorizou a partilha dos seus dados pessoais (shareMyInfo=false).");
        }
        if (stored.queried) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "CONSULT_ALREADY_CONSUMED — A consulta única deste código já foi efectuada anteriormente.");
        }
        stored.queried = true;
        return buildMockTokenResponse(stored,
                "Consulta efetuada com sucesso. Este serviço de consulta não pode ser reutilizado.");
    }

    @Override
    public ScadTokenQueryResponse validateCreditCode(String token) {
        MockCreditToken stored = creditTokens.get(token);
        if (stored == null || stored.consumed) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "TOKEN_INVALID — Código de crédito inválido, expirado ou já consumido.");
        }
        stored.consumed = true;
        return buildMockTokenResponse(stored,
                "Token validated and consumed successfully. This token cannot be reused.");
    }

    @Override
    public List<MrfFixationFileDetailDto> fetchPendingConformanceByNuit(String nuit) {
        return fetchConformanceByNuitAndBankCode(nuit, "527");
    }

    @Override
    public List<MrfFixationFileDetailDto> fetchConformanceByNuitAndBankCode(String nuit, String bankCode) {
        String code = (bankCode == null || bankCode.isBlank()) ? "527" : bankCode.trim();
        return mrfPendingByNuit.computeIfAbsent(nuit + ":" + code, key -> {
            List<MrfFixationFileDetailDto> defaults = new ArrayList<>();
            defaults.add(new MrfFixationFileDetailDto(
                    37142469L,
                    nuit,
                    "27A001141",
                    "REF-SMART-2026-0001",
                    "Banco Smart",
                    new BigDecimal("5000.00"),
                    "012027",
                    "122027",
                    "C",
                    "PENDING_CONFORMANCE",
                    Instant.now().toString(),
                    code,
                    null,
                    true,
                    1L,
                    12
            ));
            return defaults;
        });
    }

    @Override
    public Map<String, Object> updateFixationConformance(MrfConformanceUpdateRequest request) {
        for (MrfFixationFileDetailDto dto : request.scvdFixationFileDetailDTOs()) {
            String code = (dto.deductionTypeCode() == null || dto.deductionTypeCode().isBlank()) ? "527" : dto.deductionTypeCode();
            List<MrfFixationFileDetailDto> list = mrfPendingByNuit.computeIfAbsent(dto.employeeNuit() + ":" + code, k -> new ArrayList<>());
            list.removeIf(item -> dto.bankReference() != null && dto.bankReference().equalsIgnoreCase(item.bankReference()));
            list.add(dto);
        }
        return Map.of(
                "status", "CONFORMANCE_UPDATED",
                "updatedCount", request.scvdFixationFileDetailDTOs().size(),
                "message", "Conformidade MRF actualizada com sucesso (mock)."
        );
    }

    @Override
    public ScvdFixationOrderDto submitFixationOrder(ScvdFixationSubmitRequest request) {
        return fixationStore.submit(request);
    }

    @Override
    public List<ScvdFixationOrderDto> listFixationOrdersByNuit(String nuit) {
        return fixationStore.listByNuit(nuit);
    }

    @Override
    public ScvdFixationOrderDto decideFixationOrder(String scvdOrderId, ScvdFixationDecisionRequest request) {
        return fixationStore.decide(scvdOrderId, request);
    }

    private ScadTokenQueryResponse buildMockTokenResponse(MockCreditToken stored, String message) {
        EmployeeAssignmentDto assignment = new EmployeeAssignmentDto(
                stored.organicCode,
                "CENTRO DE DESENVOLVIMENTO DE SISTEMAS DE INFORMAÇÃO DE FINANÇAS - CEDSIF",
                "Activo",
                "CR00311",
                "Tecnico Superior de Sistemas de Financas Publicas",
                "Contracto"
        );
        return new ScadTokenQueryResponse(
                stored.token,
                true,
                stored.nuit,
                stored.organicCode,
                stored.scope,
                stored.contact,
                "banco-smart",
                "smart-cash-app",
                String.valueOf(Instant.now().toEpochMilli()),
                message,
                "Carlos Alberto Matusse",
                "1978-07-26 00:00:00.0",
                "carlos.matusse@estado.gov.mz",
                stored.contact,
                stored.organicCode + " - " + assignment.organicDescription(),
                assignment.organicDescription(),
                assignment.assignmentType(),
                assignment.assignmentStatus(),
                assignment.careerCode(),
                assignment.careerDescription(),
                List.of(assignment),
                new BigDecimal("52642.79")
        );
    }
}
