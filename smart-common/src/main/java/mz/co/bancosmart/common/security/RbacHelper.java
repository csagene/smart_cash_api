package mz.co.bancosmart.common.security;

import java.util.Set;

/**
 * Utilitário leve de controlo de acesso baseado em perfis (RBAC)
 * sobre os cabeçalhos injectados pelo API Gateway (X-Actor-Id, X-Actor-Role)
 * ou chamadas internas entre microsserviços (X-Internal-Key).
 */
public final class RbacHelper {

    public static final String HEADER_ACTOR_ID = "X-Actor-Id";
    public static final String HEADER_ACTOR_ROLE = "X-Actor-Role";
    public static final String HEADER_INTERNAL_KEY = "X-Internal-Key";

    public static final String ROLE_ADMIN = "ROLE_ADMIN";
    public static final String ROLE_BANK_OFFICER = "ROLE_BANK_OFFICER";
    public static final String ROLE_AUDITOR = "ROLE_AUDITOR";
    public static final String ROLE_SUPPORT_AGENT = "ROLE_SUPPORT_AGENT";
    public static final String ROLE_FAE = "ROLE_FAE";
    public static final String ROLE_INTERNAL = "ROLE_INTERNAL";

    private RbacHelper() {}

    public static boolean isAuthorized(boolean enforceRbac,
                                       String actorRole,
                                       String internalKeyHeader,
                                       String expectedInternalKey,
                                       String... allowedRoles) {
        if (!enforceRbac) {
            return true;
        }
        if (expectedInternalKey != null && !expectedInternalKey.isBlank()
                && expectedInternalKey.equals(internalKeyHeader)) {
            return true;
        }
        if (actorRole == null || actorRole.isBlank()) {
            return false;
        }
        Set<String> allowed = Set.of(allowedRoles);
        return allowed.contains(actorRole) || ROLE_ADMIN.equals(actorRole);
    }
}
