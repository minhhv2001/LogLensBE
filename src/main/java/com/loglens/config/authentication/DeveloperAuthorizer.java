package com.loglens.config.authentication;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loglens.config.exception.IngestException;
import com.loglens.helper.DeviceIdentity;
import com.loglens.oracle.entity.LlDeveloper;
import com.loglens.oracle.repository.LlDeveloperRepository;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.Base64;
import java.util.Collections;
import java.util.UUID;

/**
 * JWT identifies an active Dev; changing password or logging out revokes older versions.
 */
@Component
public class DeveloperAuthorizer {
    private static final long MAX_SESSION_SECONDS = 5 * 24 * 60 * 60L;

    public static final class Session {
        public final LlDeveloper developer;
        public final long version;
        public final String deviceId;
        public final Instant expiresAt;

        Session(LlDeveloper developer, long version, String deviceId, Instant expiresAt) {
            this.developer = developer;
            this.version = version;
            this.deviceId = deviceId;
            this.expiresAt = expiresAt;
        }
    }

    private final LlDeveloperRepository developers;
    private final ObjectMapper mapper;
    private final JwtEncoder encoder;
    private final NimbusJwtDecoder decoder;
    private final byte[] secret;
    private final long ttl;

    public DeveloperAuthorizer(LlDeveloperRepository developers, ObjectMapper mapper,
            @Value("${loglens.auth.jwt-secret:${LOGLENS_JWT_SECRET:}}") String configured,
            @Value("${loglens.auth.token-seconds:432000}") long ttl) {
        this.developers = developers;
        this.mapper = mapper;
        this.secret = configured.getBytes(StandardCharsets.UTF_8);
        this.ttl = Math.max(300, Math.min(MAX_SESSION_SECONDS, ttl));
        if (secret.length == 0) {
            encoder = null;
            decoder = null;
            return;
        }
        if (secret.length < 32)
            throw new IllegalArgumentException("LOGLENS_JWT_SECRET cần tối thiểu 32 byte ngẫu nhiên");
        SecretKeySpec key = new SecretKeySpec(secret, "HmacSHA256");
        encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer("LogLensBE"));
    }

    public void configured() {
        if (encoder == null)
            throw new IngestException(HttpStatus.SERVICE_UNAVAILABLE, "AUTH_NOT_CONFIGURED",
                    "Server chưa cấu hình khóa đăng nhập JWT");
    }

    public boolean enabled() {
        return encoder != null;
    }

    public boolean accepts(HttpServletRequest request) {
        String value = request.getHeader("Authorization");
        return value != null && value.startsWith("Bearer eyJ");
    }

    public Session session(HttpServletRequest request) {
        configured();
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ") || header.length() > 8192) throw unauthorized();
        try {
            Jwt jwt = decoder.decode(header.substring(7));
            Instant deadline = jwt.getExpiresAt(), issued = jwt.getIssuedAt();
            // Enforce the exact deadline even though the JWT library permits clock skew.
            if (deadline == null || issued == null || !deadline.isAfter(Instant.now())
                    || deadline.isAfter(issued.plusSeconds(MAX_SESSION_SECONDS))) throw unauthorized();
            if (jwt.getAudience() == null || !jwt.getAudience().contains("loglens-app") ||
                    !"dev".equals(jwt.getClaimAsString("scope")))
                throw unauthorized();
            String device = DeviceIdentity.from(request);
            if (!device.equals(jwt.getClaimAsString("deviceId"))) throw unauthorized();
            long id = Long.parseLong(jwt.getSubject());
            Object version = jwt.getClaim("ver");
            if (!(version instanceof Number)) throw unauthorized();
            LlDeveloper developer = developers.findById(id).orElseThrow(DeveloperAuthorizer::unauthorized);
            long value = ((Number) version).longValue();
            if (!Integer.valueOf(1).equals(developer.getStatus()) || value != version(developer)) throw unauthorized();
            return new Session(developer, value, device, deadline);
        } catch (JwtException | IllegalArgumentException invalid) {
            throw unauthorized();
        }
    }

    public LlDeveloper require(HttpServletRequest request) {
        return session(request).developer;
    }

    public ObjectNode issue(LlDeveloper developer, String device) {
        // Only password login starts a fresh five-day session.
        return issue(developer, device, Instant.now().plusSeconds(ttl));
    }

    public ObjectNode issue(LlDeveloper developer, String device, Instant sessionDeadline) {
        configured();
        Instant now = Instant.now();
        if (sessionDeadline == null || !sessionDeadline.isAfter(now)) throw unauthorized();
        Instant expires = sessionDeadline.isAfter(now.plusSeconds(ttl)) ? now.plusSeconds(ttl) : sessionDeadline;
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer("LogLensBE").subject(String.valueOf(developer.getId()))
                .audience(Collections.singletonList("loglens-app")).issuedAt(now).expiresAt(expires)
                .id(UUID.randomUUID().toString())
                .claim("ver", version(developer)).claim("scope", "dev").claim("deviceId", device).build();
        String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        ObjectNode response = mapper.createObjectNode();
        response.put("accessToken", token);
        response.put("tokenType", "Bearer");
        response.put("expiresAt", expires.toEpochMilli());
        response.put("deviceId", device);
        response.set("developer", profile(developer));
        return response;
    }

    public ObjectNode profile(LlDeveloper developer) {
        ObjectNode result = mapper.createObjectNode();
        result.put("id", String.valueOf(developer.getId()));
        result.put("username", developer.getUsername());
        result.put("name", developer.getNameDeveloper());
        result.put("email", developer.getEmail());
        result.put("role", developer.getUserRole());
        result.put("code", developer.getCodeDeveloper());
        result.put("phoneNumber", developer.getPhoneNumber());
        result.put("avatarImage", developer.getAvatarImage());
        result.put("status", developer.getStatus());
        result.put("emailVerified", developer.getEmailVerifiedDate() != null);
        if (developer.getCreatedDate() == null) result.putNull("createdAt");
        else result.put("createdAt", developer.getCreatedDate().toEpochMilli());
        if (developer.getLoginDate() == null) result.putNull("lastLoginAt");
        else result.put("lastLoginAt", developer.getLoginDate().toEpochMilli());
        return result;
    }

    public String otpHash(String purpose, long id, String code) {
        configured();
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(
                    mac.doFinal(("otp:" + purpose + ":" + id + ":" + code).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static long version(LlDeveloper developer) {
        return developer.getAuthVersion() == null ? 0 : developer.getAuthVersion();
    }

    public static IngestException unauthorized() {
        return new IngestException(HttpStatus.UNAUTHORIZED, "INVALID_SESSION",
                "Phiên đăng nhập không hợp lệ hoặc đã hết hạn. Vui lòng đăng nhập lại.");
    }
}
