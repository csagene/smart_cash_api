package mz.co.bancosmart.agent.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import mz.co.bancosmart.agent.domain.SupportAgentEntity;
import mz.co.bancosmart.agent.messaging.AgentAuditPublisher;
import mz.co.bancosmart.agent.repository.SupportAgentRepository;
import mz.co.bancosmart.common.dto.ApiResponse;
import mz.co.bancosmart.common.security.RbacHelper;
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
@Tag(name = "2. Agentes de Suporte (Contrato TTL & Device Binding)", description = "Cadastro, login controlado por dispositivo/validade e revogação imediata de Agentes externos")
public class SupportAgentController {

    private final SupportAgentRepository repository;
    private final AgentAuditPublisher auditPublisher;

    @Value("${bancosmart.security.jwt-secret:}")
    private String jwtSecret;

    @Value("${bancosmart.security.enforce-rbac:false}")
    private boolean enforceRbac;

    @Value("${bancosmart.security.internal-key:BancoSmart-Internal-Service-Key-2026}")
    private String internalKey;

    public SupportAgentController(SupportAgentRepository repository,
                                  AgentAuditPublisher auditPublisher) {
        this.repository = repository;
        this.auditPublisher = auditPublisher;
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

    @Operation(summary = "Listar Agentes de Suporte", description = "Retorna todos os agentes externos cadastrados (Requer ROLE_ADMIN).")
    @GetMapping
    public ResponseEntity<ApiResponse<List<SupportAgentEntity>>> listAgents(
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas administradores podem listar agentes."));
        }
        return ResponseEntity.ok(ApiResponse.ok("Lista de Agentes de Suporte.", repository.findAll()));
    }

    @Operation(summary = "Cadastrar Agente de Suporte", description = "Cria um agente externo com data de expiração do contrato (TTL) e Device ID vinculado (Requer ROLE_ADMIN).")
    @PostMapping
    public ResponseEntity<ApiResponse<SupportAgentEntity>> registerAgent(
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ID, required = false) String actorId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @Valid @RequestBody CreateAgentRequest req) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas administradores podem cadastrar agentes."));
        }
        String code = "AGT-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        SupportAgentEntity saved = repository.save(new SupportAgentEntity(
                code, req.fullName(), req.nuit(), req.province(),
                req.authorizedDeviceId(), req.contractEndDate()
        ));
        auditPublisher.publish("AGENT_REGISTERED", actorId != null ? actorId : "admin",
                RbacHelper.ROLE_ADMIN, code, "Agente cadastrado até " + req.contractEndDate());
        return ResponseEntity.ok(ApiResponse.ok("Agente de Suporte cadastrado com validade TTL.", saved));
    }

    @Operation(summary = "Login Modo Agente", description = "Valida estado activo, validade do contrato (TTL) e Device Binding, devolvendo JWT ROLE_SUPPORT_AGENT.")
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
        String jwt = SimpleJwtUtil.generateToken(agent.getAgentCode(), RbacHelper.ROLE_SUPPORT_AGENT, 28800, jwtSecret);
        auditPublisher.publish("AGENT_LOGIN", agent.getAgentCode(), RbacHelper.ROLE_SUPPORT_AGENT,
                agent.getAgentCode(), "Login autorizado no dispositivo " + req.deviceId());
        return ResponseEntity.ok(ApiResponse.ok("Login Modo Agente autorizado.", Map.of(
                "agentCode", agent.getAgentCode(),
                "role", RbacHelper.ROLE_SUPPORT_AGENT,
                "expiresOn", agent.getContractEndDate().toString(),
                "token", jwt
        )));
    }

    @Operation(summary = "Revogar Acesso do Agente em 1 Clique", description = "Bloqueia imediatamente o acesso do agente externo (Requer ROLE_ADMIN).")
    @PatchMapping("/{agentCode}/revoke")
    public ResponseEntity<ApiResponse<SupportAgentEntity>> revoke(
            @PathVariable String agentCode,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ID, required = false) String actorId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas administradores podem revogar agentes."));
        }
        return repository.findByAgentCode(agentCode)
                .map(agent -> {
                    agent.setActive(false);
                    SupportAgentEntity saved = repository.save(agent);
                    auditPublisher.publish("AGENT_REVOKED", actorId != null ? actorId : "admin",
                            RbacHelper.ROLE_ADMIN, agentCode, "Acesso do agente revogado imediatamente.");
                    return ResponseEntity.ok(ApiResponse.ok("Acesso do Agente revogado imediatamente.", saved));
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
