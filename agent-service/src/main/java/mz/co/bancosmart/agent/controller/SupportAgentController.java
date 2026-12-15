package mz.co.bancosmart.agent.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import mz.co.bancosmart.agent.domain.SupportAgentEntity;
import mz.co.bancosmart.agent.repository.SupportAgentRepository;
import mz.co.bancosmart.common.dto.ApiResponse;
import mz.co.bancosmart.common.security.SimpleJwtUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/agents")
public class SupportAgentController {

    private final SupportAgentRepository repository;

    @Value("${bancosmart.security.jwt-secret:}")
    private String jwtSecret;

    public SupportAgentController(SupportAgentRepository repository) {
        this.repository = repository;
    }

    public record CreateAgentRequest(
            @NotBlank String fullName,
            @NotBlank String nuit,
            @NotBlank String province,
            @NotBlank String authorizedDeviceId,
            @NotNull LocalDate contractEndDate
    ) {}

    public record AgentLoginRequest(
            @NotBlank String agentCode,
            @NotBlank String deviceId
    ) {}

    @GetMapping
    public ResponseEntity<ApiResponse<List<SupportAgentEntity>>> listAgents() {
        return ResponseEntity.ok(ApiResponse.ok("Lista de Agentes de Suporte.", repository.findAll()));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<SupportAgentEntity>> registerAgent(@Valid @RequestBody CreateAgentRequest req) {
        String code = "AGT-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        SupportAgentEntity saved = repository.save(new SupportAgentEntity(
                code, req.fullName(), req.nuit(), req.province(),
                req.authorizedDeviceId(), req.contractEndDate()
        ));
        return ResponseEntity.ok(ApiResponse.ok("Agente de Suporte cadastrado com validade TTL.", saved));
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<Map<String, Object>>> login(@Valid @RequestBody AgentLoginRequest req) {
        SupportAgentEntity agent = repository.findByAgentCode(req.agentCode()).orElse(null);
        if (agent == null || !agent.isActive()) {
            return ResponseEntity.status(403).body(ApiResponse.error("Credencial de Agente inexistente ou revogada."));
        }
        if (LocalDate.now().isAfter(agent.getContractEndDate())) {
            return ResponseEntity.status(403).body(ApiResponse.error("Contrato do Agente expirado (TTL vencido)."));
        }
        if (!agent.getAuthorizedDeviceId().equals(req.deviceId())) {
            return ResponseEntity.status(403).body(ApiResponse.error("Dispositivo não autorizado (Device Binding)."));
        }
        String jwt = SimpleJwtUtil.generateToken(agent.getAgentCode(), "ROLE_SUPPORT_AGENT", 28800, jwtSecret);
        return ResponseEntity.ok(ApiResponse.ok("Login Modo Agente autorizado.", Map.of(
                "agentCode", agent.getAgentCode(),
                "role", "ROLE_SUPPORT_AGENT",
                "expiresOn", agent.getContractEndDate().toString(),
                "token", jwt
        )));
    }

    @PatchMapping("/{agentCode}/revoke")
    public ResponseEntity<ApiResponse<SupportAgentEntity>> revoke(@PathVariable String agentCode) {
        return repository.findByAgentCode(agentCode)
                .map(agent -> {
                    agent.setActive(false);
                    return ResponseEntity.ok(ApiResponse.ok("Acesso do Agente revogado imediatamente.", repository.save(agent)));
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
