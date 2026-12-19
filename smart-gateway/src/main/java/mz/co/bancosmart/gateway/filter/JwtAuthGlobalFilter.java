package mz.co.bancosmart.gateway.filter;

import mz.co.bancosmart.common.security.RbacHelper;
import mz.co.bancosmart.common.security.SimpleJwtUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

@Component
public class JwtAuthGlobalFilter implements GlobalFilter, Ordered {

    @Value("${bancosmart.security.jwt-secret:BancoSmart-Credit-FAE-2026-SuperSecret-HMAC256-Key!!}")
    private String jwtSecret;

    @Value("${bancosmart.security.enforce-jwt:true}")
    private boolean enforceJwt;

    private static final List<String> PUBLIC_PREFIXES = List.of(
            "/api/v1/agents/login",
            "/api/v1/users/login",
            "/api/v1/identity/fae/",
            "/api/v1/identity/verify-biometrics",
            "/api/v1/simulations/parameters",
            "/api/v1/web-approval/",
            "/actuator/",
            "/swagger-ui",
            "/v3/api-docs"
    );

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getURI().getPath();
        if (!enforceJwt || PUBLIC_PREFIXES.stream().anyMatch(path::startsWith)) {
            return chain.filter(exchange);
        }

        String authHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
            return exchange.getResponse().setComplete();
        }

        try {
            Map<String, String> claims = SimpleJwtUtil.validateAndExtract(authHeader.substring(7), jwtSecret);
            ServerHttpRequest mutated = exchange.getRequest().mutate()
                    .header(RbacHelper.HEADER_ACTOR_ID, claims.get("sub"))
                    .header(RbacHelper.HEADER_ACTOR_ROLE, claims.get("role"))
                    .build();
            return chain.filter(exchange.mutate().request(mutated).build());
        } catch (Exception ex) {
            exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
            return exchange.getResponse().setComplete();
        }
    }

    @Override
    public int getOrder() {
        return -10;
    }
}
