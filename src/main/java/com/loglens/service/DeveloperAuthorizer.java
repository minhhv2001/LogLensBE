package com.loglens.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.loglens.exception.IngestException;
import com.loglens.oracle.entity.LlDeveloper;
import com.loglens.oracle.repository.LlDeveloperRepository;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;

/**
 * JWT identifies an active Dev; changing password or logging out revokes older versions.
 */
@Component
public class DeveloperAuthorizer {
    public static final class Session {
        public final LlDeveloper developer;
        public final long version;
        public final String deviceId;

        Session(LlDeveloper developer, long version, String deviceId) {
            this.developer = developer;
            this.version = version;
            this.deviceId = deviceId;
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
                               @Value("${loglens.auth.token-seconds:3600}") long ttl) {
        this.developers = developers;
        this.mapper = mapper;
        this.secret = configured.getBytes(StandardCharsets.UTF_8);
        this.ttl = Math.max(300, Math.min(86400, ttl));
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
            throw new IngestException(HttpStatus.SERVICE_UNAVAILABLE, "AUTH_NOT_CONFIGURED", "Server chưa cấu hình khóa đăng nhập JWT");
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
            if (jwt.getAudience() == null || !jwt.getAudience().contains("loglens-app") || !"dev".equals(jwt.getClaimAsString("scope")))
                throw unauthorized();
            String device = DeviceIdentity.from(request);
            if (!device.equals(jwt.getClaimAsString("deviceId"))) throw unauthorized();
            long id = Long.parseLong(jwt.getSubject());
            Object version = jwt.getClaim("ver");
            if (!(version instanceof Number)) throw unauthorized();
            LlDeveloper developer = developers.findById(id).orElseThrow(DeveloperAuthorizer::unauthorized);
            long value = ((Number) version).longValue();
            if (!Integer.valueOf(1).equals(developer.getStatus()) || value != version(developer)) throw unauthorized();
            return new Session(developer, value, device);
        } catch (JwtException | IllegalArgumentException invalid) {
            throw unauthorized();
        }
    }

    public LlDeveloper require(HttpServletRequest request) {
        return session(request).developer;
    }

    public ObjectNode issue(LlDeveloper developer, String device) {
        configured();
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer("LogLensBE").subject(String.valueOf(developer.getId()))
                .audience(Collections.singletonList("loglens-app")).issuedAt(now).expiresAt(now.plusSeconds(ttl)).id(UUID.randomUUID().toString())
                .claim("ver", version(developer)).claim("scope", "dev").claim("deviceId", device).build();
        String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        ObjectNode response = mapper.createObjectNode();
        response.put("accessToken", token);
        response.put("tokenType", "Bearer");
        response.put("expiresAt", now.plusSeconds(ttl).toEpochMilli());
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
        result.put("emailVerified", developer.getEmailVerifiedDate() != null);
        return result;
    }

    public String otpHash(String purpose, long id, String code) {
        configured();
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(("otp:" + purpose + ":" + id + ":" + code).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static long version(LlDeveloper developer) {
        return developer.getAuthVersion() == null ? 0 : developer.getAuthVersion();
    }

    public static IngestException unauthorized() {
        return new IngestException(HttpStatus.UNAUTHORIZED, "INVALID_SESSION", "Phiên đăng nhập không hợp lệ hoặc đã hết hạn. Vui lòng đăng nhập lại.");
    }
}
