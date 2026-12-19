package mz.co.bancosmart.user.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import mz.co.bancosmart.agent.messaging.AgentAuditPublisher;
import mz.co.bancosmart.common.dto.ApiResponse;
import mz.co.bancosmart.common.security.RbacHelper;
import mz.co.bancosmart.common.security.SimpleJwtUtil;
import mz.co.bancosmart.user.domain.BackofficeUserEntity;
import mz.co.bancosmart.user.repository.BackofficeUserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Gestão de Utilizadores Internos do Portal Web Backoffice (Banco Smart):
 * Perfis suportados: ROLE_ADMIN, ROLE_BANK_OFFICER, ROLE_AUDITOR.
 */
@RestController
@CrossOrigin(origins = "*")
@RequestMapping("/api/v1/users")
@Tag(name = "2B. Gestão de Utilizadores Web (Backoffice Banco Smart)", description = "Autenticação Web JWT, criação, edição, perfis RBAC, bloqueio e reset de senha dos utilizadores internos do Banco Smart")
public class BackofficeUserController {

    private static final String PASSWORD_SALT = "BancoSmart-Salt-2026::";
    private static final Set<String> VALID_ROLES = Set.of(
            RbacHelper.ROLE_ADMIN,
            RbacHelper.ROLE_BANK_OFFICER,
            RbacHelper.ROLE_AUDITOR
    );

    private final BackofficeUserRepository userRepo;
    private final AgentAuditPublisher auditPublisher;

    @Value("${bancosmart.security.jwt-secret:BancoSmart-Credit-FAE-2026-SuperSecret-HMAC256-Key!!}")
    private String jwtSecret;

    @Value("${bancosmart.security.enforce-rbac:false}")
    private boolean enforceRbac;

    @Value("${bancosmart.security.internal-key:BancoSmart-Internal-Service-Key-2026}")
    private String internalKey;

    public BackofficeUserController(BackofficeUserRepository userRepo,
                                    AgentAuditPublisher auditPublisher) {
        this.userRepo = userRepo;
        this.auditPublisher = auditPublisher;
    }

    public record UserLoginRequest(
            @NotBlank String usernameOrEmail,
            @NotBlank String password
    ) {}

    public record CreateUserRequest(
            @NotBlank String username,
            @NotBlank String fullName,
            @NotBlank @Email String email,
            String phoneNumber,
            @NotBlank String role,
            String department,
            @NotBlank String password
    ) {}

    public record UpdateUserRequest(
            @NotBlank String fullName,
            @NotBlank @Email String email,
            String phoneNumber,
            @NotBlank String role,
            String department,
            Boolean active
    ) {}

    public record StatusRequest(@NotNull Boolean active) {}
    public record ResetPasswordRequest(@NotBlank String newPassword) {}

    public static String hashPassword(String rawPassword) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest((PASSWORD_SALT + rawPassword).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("Erro ao calcular hash de password.", e);
        }
    }

    @Operation(summary = "Login Portal Web Backoffice", description = "Autentica utilizador interno do Banco Smart (username ou email + password) e devolve JWT.")
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<Map<String, Object>>> login(@Valid @RequestBody UserLoginRequest req) {
        String identifier = req.usernameOrEmail().trim();
        BackofficeUserEntity user = userRepo.findByUsernameIgnoreCase(identifier)
                .or(() -> userRepo.findByEmailIgnoreCase(identifier))
                .orElse(null);

        if (user == null || !user.isActive()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error("Credenciais inválidas ou utilizador desactivado."));
        }
        String hashed = hashPassword(req.password());
        if (!hashed.equals(user.getPasswordHash())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error("Credenciais inválidas."));
        }

        String jwt = SimpleJwtUtil.generateToken(user.getUsername(), user.getRole(), 28800, jwtSecret);
        auditPublisher.publish("BACKOFFICE_USER_LOGIN", user.getUsername(), user.getRole(),
                user.getUsername(), "Login efectuado no Portal Web Backoffice.");

        return ResponseEntity.ok(ApiResponse.ok("Login no Portal Web autorizado.", Map.of(
                "id", user.getId(),
                "username", user.getUsername(),
                "fullName", user.getFullName(),
                "email", user.getEmail(),
                "role", user.getRole(),
                "department", user.getDepartment() == null ? "" : user.getDepartment(),
                "token", jwt
        )));
    }

    @Operation(summary = "Listar Utilizadores Internos", description = "Lista todos os utilizadores do Portal Web Backoffice (Requer ROLE_ADMIN).")
    @GetMapping
    public ResponseEntity<ApiResponse<List<BackofficeUserEntity>>> listUsers(
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas administradores podem listar utilizadores."));
        }
        return ResponseEntity.ok(ApiResponse.ok("Utilizadores internos do Banco Smart.", userRepo.findAllByOrderByIdAsc()));
    }

    @Operation(summary = "Obter Detalhes de Utilizador", description = "Consulta um utilizador interno pelo ID (Requer ROLE_ADMIN).")
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<BackofficeUserEntity>> getUser(
            @PathVariable Long id,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas administradores podem consultar utilizadores."));
        }
        return userRepo.findById(id)
                .map(u -> ResponseEntity.ok(ApiResponse.ok("Detalhes do utilizador.", u)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiResponse.error("Utilizador não encontrado.")));
    }

    @Operation(summary = "Criar Utilizador Web Backoffice", description = "Regista um novo administrador, analista de crédito ou auditor (Requer ROLE_ADMIN).")
    @PostMapping
    public ResponseEntity<ApiResponse<BackofficeUserEntity>> createUser(
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ID, required = false) String actorId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @Valid @RequestBody CreateUserRequest req) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas administradores podem criar utilizadores."));
        }
        String normalizedRole = req.role().trim().toUpperCase();
        if (!VALID_ROLES.contains(normalizedRole)) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Perfil inválido. Use ROLE_ADMIN, ROLE_BANK_OFFICER ou ROLE_AUDITOR."));
        }
        if (userRepo.findByUsernameIgnoreCase(req.username().trim()).isPresent()
                || userRepo.findByEmailIgnoreCase(req.email().trim()).isPresent()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiResponse.error("Já existe um utilizador com esse username ou email."));
        }

        BackofficeUserEntity entity = new BackofficeUserEntity();
        entity.setUsername(req.username().trim().toLowerCase());
        entity.setFullName(req.fullName().trim());
        entity.setEmail(req.email().trim().toLowerCase());
        entity.setPhoneNumber(req.phoneNumber());
        entity.setRole(normalizedRole);
        entity.setDepartment(req.department());
        entity.setPasswordHash(hashPassword(req.password()));
        entity.setActive(true);
        entity.setUpdatedAt(Instant.now());

        BackofficeUserEntity saved = userRepo.save(entity);
        auditPublisher.publish("BACKOFFICE_USER_CREATED", actorId != null ? actorId : "admin",
                RbacHelper.ROLE_ADMIN, saved.getUsername(), "Utilizador criado com perfil " + saved.getRole());

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Utilizador Web criado com sucesso.", saved));
    }

    @Operation(summary = "Actualizar Utilizador Web", description = "Actualiza nome, email, telefone, departamento e perfil RBAC (Requer ROLE_ADMIN).")
    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<BackofficeUserEntity>> updateUser(
            @PathVariable Long id,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ID, required = false) String actorId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @Valid @RequestBody UpdateUserRequest req) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas administradores podem actualizar utilizadores."));
        }
        String normalizedRole = req.role().trim().toUpperCase();
        if (!VALID_ROLES.contains(normalizedRole)) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Perfil inválido. Use ROLE_ADMIN, ROLE_BANK_OFFICER ou ROLE_AUDITOR."));
        }

        return userRepo.findById(id)
                .map(u -> {
                    u.setFullName(req.fullName().trim());
                    u.setEmail(req.email().trim().toLowerCase());
                    u.setPhoneNumber(req.phoneNumber());
                    u.setRole(normalizedRole);
                    u.setDepartment(req.department());
                    if (req.active() != null) u.setActive(req.active());
                    u.setUpdatedAt(Instant.now());
                    BackofficeUserEntity saved = userRepo.save(u);
                    auditPublisher.publish("BACKOFFICE_USER_UPDATED", actorId != null ? actorId : "admin",
                            RbacHelper.ROLE_ADMIN, saved.getUsername(), "Perfil/dados actualizados.");
                    return ResponseEntity.ok(ApiResponse.ok("Utilizador actualizado.", saved));
                })
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiResponse.error("Utilizador não encontrado.")));
    }

    @Operation(summary = "Activar/Desactivar Utilizador Web", description = "Bloqueia ou reactiva o acesso de um utilizador interno (Requer ROLE_ADMIN).")
    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<BackofficeUserEntity>> toggleStatus(
            @PathVariable Long id,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ID, required = false) String actorId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @Valid @RequestBody StatusRequest req) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas administradores podem alterar o estado."));
        }
        return userRepo.findById(id)
                .map(u -> {
                    u.setActive(req.active());
                    u.setUpdatedAt(Instant.now());
                    BackofficeUserEntity saved = userRepo.save(u);
                    auditPublisher.publish("BACKOFFICE_USER_STATUS", actorId != null ? actorId : "admin",
                            RbacHelper.ROLE_ADMIN, saved.getUsername(), "Estado alterado para active=" + req.active());
                    return ResponseEntity.ok(ApiResponse.ok("Estado do utilizador actualizado.", saved));
                })
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiResponse.error("Utilizador não encontrado.")));
    }

    @Operation(summary = "Redefinir Password de Utilizador Web", description = "Altera a password de um utilizador interno (Requer ROLE_ADMIN).")
    @PatchMapping("/{id}/reset-password")
    public ResponseEntity<ApiResponse<Map<String, Object>>> resetPassword(
            @PathVariable Long id,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ID, required = false) String actorId,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @Valid @RequestBody ResetPasswordRequest req) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas administradores podem redefinir passwords."));
        }
        return userRepo.findById(id)
                .map(u -> {
                    u.setPasswordHash(hashPassword(req.newPassword()));
                    u.setUpdatedAt(Instant.now());
                    userRepo.save(u);
                    auditPublisher.publish("BACKOFFICE_USER_PASSWORD_RESET", actorId != null ? actorId : "admin",
                            RbacHelper.ROLE_ADMIN, u.getUsername(), "Password redefinida pelo administrador.");
                    return ResponseEntity.ok(ApiResponse.ok("Password redefinida com sucesso.",
                            Map.<String, Object>of("id", u.getId(), "username", u.getUsername())));
                })
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiResponse.error("Utilizador não encontrado.")));
    }
}
