package mz.co.bancosmart.common.security;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

/**
 * Utilitário HMAC-SHA256 JWT leve e sem dependências externas,
 * partilhado entre o API Gateway (WebFlux) e os 6 microsserviços (WebMVC).
 */
public final class SimpleJwtUtil {

    private static final String DEFAULT_SECRET = "BancoSmart-Credit-FAE-2026-SuperSecret-HMAC256-Key!!";

    private SimpleJwtUtil() {}

    public static String generateToken(String subject, String role, long ttlSeconds, String secret) {
        String key = (secret == null || secret.isBlank()) ? DEFAULT_SECRET : secret;
        long now = Instant.now().getEpochSecond();
        long exp = now + ttlSeconds;

        String headerJson = "{\"alg\":\"HS256\",\"typ\":\"JWT\"}";
        String payloadJson = "{\"sub\":\"" + escape(subject) + "\",\"role\":\"" + escape(role)
                + "\",\"iat\":" + now + ",\"exp\":" + exp + "}";

        String headerB64 = b64Url(headerJson.getBytes(StandardCharsets.UTF_8));
        String payloadB64 = b64Url(payloadJson.getBytes(StandardCharsets.UTF_8));
        String signatureB64 = sign(headerB64 + "." + payloadB64, key);

        return headerB64 + "." + payloadB64 + "." + signatureB64;
    }

    public static Map<String, String> validateAndExtract(String token, String secret) {
        String key = (secret == null || secret.isBlank()) ? DEFAULT_SECRET : secret;
        if (token == null || token.split("\\.").length != 3) {
            throw new IllegalArgumentException("JWT malformado.");
        }
        String[] parts = token.split("\\.");
        String expectedSig = sign(parts[0] + "." + parts[1], key);
        if (!expectedSig.equals(parts[2])) {
            throw new IllegalArgumentException("Assinatura JWT inválida.");
        }
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        long exp = extractLong(payload, "exp");
        if (Instant.now().getEpochSecond() > exp) {
            throw new IllegalArgumentException("Token JWT expirado.");
        }
        return Map.of(
                "sub", extractString(payload, "sub"),
                "role", extractString(payload, "role")
        );
    }

    private static String sign(String data, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return b64Url(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("Erro ao assinar JWT", e);
        }
    }

    private static String b64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("\"", "\\\"");
    }

    private static String extractString(String json, String field) {
        String token = "\"" + field + "\":\"";
        int start = json.indexOf(token);
        if (start < 0) return "";
        start += token.length();
        int end = json.indexOf("\"", start);
        return end < 0 ? "" : json.substring(start, end);
    }

    private static long extractLong(String json, String field) {
        String token = "\"" + field + "\":";
        int start = json.indexOf(token);
        if (start < 0) return 0L;
        start += token.length();
        int end = start;
        while (end < json.length() && Character.isDigit(json.charAt(end))) end++;
        return Long.parseLong(json.substring(start, end));
    }
}
