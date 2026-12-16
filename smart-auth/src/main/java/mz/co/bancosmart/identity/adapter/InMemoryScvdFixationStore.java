package mz.co.bancosmart.identity.adapter;

import mz.co.bancosmart.common.dto.ScvdFixationDecisionRequest;
import mz.co.bancosmart.common.dto.ScvdFixationOrderDto;
import mz.co.bancosmart.common.dto.ScvdFixationSubmitRequest;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Repositório em memória que simula a gestão de pedidos de fixação do SCVD
 * enquanto bancosmart.scvd.fixation-mode=mock (até recebermos os curls oficiais do SCVD).
 */
final class InMemoryScvdFixationStore {

    private final Map<String, ScvdFixationOrderDto> orders = new ConcurrentHashMap<>();

    ScvdFixationOrderDto submit(ScvdFixationSubmitRequest req) {
        String orderId = "SCVD-FIX-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        ScvdFixationOrderDto order = new ScvdFixationOrderDto(
                orderId,
                req.nuit(),
                "Banco Smart",
                req.requestedAmountMzn(),
                req.termMonths(),
                req.monthlyInstallmentMzn(),
                "PENDING_FAE_APPROVAL",
                Instant.now(),
                Map.of("source", "SCVD_FIXATION_MOCK", "bankCode", req.bankCode() == null ? "BANCO_SMART" : req.bankCode())
        );
        orders.put(orderId, order);
        return order;
    }

    List<ScvdFixationOrderDto> listByNuit(String nuit) {
        return orders.values().stream()
                .filter(o -> nuit.equals(o.nuit()))
                .toList();
    }

    ScvdFixationOrderDto decide(String orderId, ScvdFixationDecisionRequest req) {
        String nextStatus = "APPROVE".equalsIgnoreCase(req.decision()) ? "APPROVED_BY_FAE" : "REJECTED_BY_FAE";
        ScvdFixationOrderDto existing = orders.get(orderId);
        ScvdFixationOrderDto updated = new ScvdFixationOrderDto(
                orderId,
                existing != null ? existing.nuit() : req.nuit(),
                existing != null ? existing.institutionName() : "Banco Smart",
                existing != null ? existing.requestedAmountMzn() : null,
                existing != null ? existing.termMonths() : 0,
                existing != null ? existing.monthlyInstallmentMzn() : null,
                nextStatus,
                existing != null ? existing.createdAt() : Instant.now(),
                Map.of("source", "SCVD_FIXATION_MOCK", "decision", nextStatus, "otpVerified", req.otpVerified())
        );
        orders.put(orderId, updated);
        return updated;
    }
}
