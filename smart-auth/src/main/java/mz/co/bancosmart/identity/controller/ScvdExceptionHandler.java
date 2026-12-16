package mz.co.bancosmart.identity.controller;

import mz.co.bancosmart.common.dto.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

@RestControllerAdvice
public class ScvdExceptionHandler {

    @ExceptionHandler(ResourceAccessException.class)
    public ResponseEntity<ApiResponse<Void>> handleScvdTimeout(ResourceAccessException ex) {
        return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).body(ApiResponse.error(
                "Tempo limite excedido ao comunicar com o servidor SCVD (timeout). "
                + "Verifique a ligação de rede ao CEDSIF ou use SCVD_MODE=mock para testes locais."));
    }

    @ExceptionHandler(RestClientResponseException.class)
    public ResponseEntity<ApiResponse<Void>> handleScvdHttpError(RestClientResponseException ex) {
        if (ex.getStatusCode().value() == 401) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(ApiResponse.error(
                    "Falha de autenticação OAuth2 no servidor SCVD (HTTP 401). "
                    + "Verifique SCVD_BASIC_AUTH / SCVD_USERNAME / SCVD_PASSWORD ou utilize SCVD_MODE=mock para testes locais."));
        }
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(ApiResponse.error(
                "Erro ao comunicar com o servidor SCVD (HTTP " + ex.getStatusCode().value() + "): " + ex.getStatusText()));
    }
}
