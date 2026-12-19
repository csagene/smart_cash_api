package mz.co.bancosmart.identity.controller;

import mz.co.bancosmart.common.dto.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

/**
 * Mapeia os códigos HTTP do SCVD/SCAD/MRF conforme a Secção 5 do Guia Técnico de Integração SCVD:
 * - 400 Bad Request: campos obrigatórios ausentes
 * - 403 Forbidden: SHARE_NOT_AUTHORIZED em /query
 * - 404 Not Found: TOKEN_INVALID ou código expirado/já consumido
 * - 409 Conflict: CONSULT_ALREADY_CONSUMED em /query
 * - 401 Unauthorized (OAuth2 SCVD): 502 Bad Gateway
 * - Timeout de rede/MEX: 504 Gateway Timeout
 */
@RestControllerAdvice
public class ScvdExceptionHandler {

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiResponse<Void>> handleResponseStatus(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode())
                .body(ApiResponse.error(ex.getReason() != null ? ex.getReason() : ex.getMessage()));
    }

    @ExceptionHandler(ResourceAccessException.class)
    public ResponseEntity<ApiResponse<Void>> handleScvdTimeout(ResourceAccessException ex) {
        return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).body(ApiResponse.error(
                "Tempo limite excedido ao comunicar com o servidor SCVD (timeout). "
                + "Verifique a ligação de rede ao CEDSIF ou use SCVD_MODE=mock para testes locais."));
    }

    @ExceptionHandler(RestClientResponseException.class)
    public ResponseEntity<ApiResponse<Void>> handleScvdHttpError(RestClientResponseException ex) {
        int code = ex.getStatusCode().value();
        String body = ex.getResponseBodyAsString();
        String detail = (body != null && !body.isBlank()) ? body : ex.getStatusText();

        return switch (code) {
            case 400 -> ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error("Parâmetros inválidos enviados ao SCVD: " + detail));
            case 401 -> ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(ApiResponse.error(
                    "Falha de autenticação OAuth2 no servidor SCVD (HTTP 401). "
                    + "Verifique SCVD_BASIC_AUTH / SCVD_USERNAME / SCVD_PASSWORD ou utilize SCVD_MODE=mock para testes locais."));
            case 403 -> ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error("SHARE_NOT_AUTHORIZED — O FAE não autorizou a partilha dos seus dados pessoais: " + detail));
            case 404 -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("TOKEN_INVALID — Código de crédito inválido, expirado ou já consumido: " + detail));
            case 409 -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiResponse.error("CONSULT_ALREADY_CONSUMED — A consulta única deste código de crédito já foi efectuada: " + detail));
            default -> ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(ApiResponse.error(
                    "Erro ao comunicar com o servidor SCVD (HTTP " + code + "): " + detail));
        };
    }
}
