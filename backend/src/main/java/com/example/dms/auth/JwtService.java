package com.example.dms.auth;

import com.example.dms.user.AppUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Arrays;
import java.util.Date;
import java.util.HexFormat;
import java.util.Set;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

    private static final int MIN_SECRET_LENGTH = 32;

    private static final String DEFAULT_SECRET = "dms-lite-secret-key-must-be-at-least-32-characters";

    private static final String LOCAL_DEV_SECRET = "dms-lite-local-dev-only-secret-key-at-least-32-bytes";

    private static final String TEST_ONLY_SECRET = "dms-lite-test-only-secret-key-at-least-32-bytes";

    private static final Set<String> UNSAFE_PRODUCTION_SECRETS = Set.of(
        DEFAULT_SECRET,
        LOCAL_DEV_SECRET,
        TEST_ONLY_SECRET,
        "change-me-minimum-32-characters",
        "replace-with-strong-random-64-char-secret"
    );

    private final Environment environment;

    @Value("${app.jwt.secret:}")
    private String secret;

    @Value("${app.jwt.secret-previous:}")
    private String previousSecret;

    @Value("${app.jwt.minutes}")
    private long minutes;

    public JwtService(Environment environment) {
        this.environment = environment;
    }

    @PostConstruct
    void validateSecret() {
        if (secret == null || secret.isBlank() || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_LENGTH) {
            throw new IllegalStateException("APP_JWT_SECRET must be at least 32 bytes");
        }

        if (minutes <= 0) {
            throw new IllegalStateException("APP_JWT_MINUTES must be greater than zero");
        }

        boolean localOrTestProfile = isLocalOrTestProfile();
        if (!localOrTestProfile && UNSAFE_PRODUCTION_SECRETS.contains(secret)) {
            throw new IllegalStateException("APP_JWT_SECRET must not use a known default secret outside local/test profiles");
        }

        if (previousSecret != null && !previousSecret.isBlank()) {
            if (previousSecret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_LENGTH) {
                throw new IllegalStateException("APP_JWT_SECRET_PREVIOUS must be at least 32 bytes");
            }
            if (!localOrTestProfile && UNSAFE_PRODUCTION_SECRETS.contains(previousSecret)) {
                throw new IllegalStateException("APP_JWT_SECRET_PREVIOUS must not use a known default secret outside local/test profiles");
            }
        }
    }

    private boolean isLocalOrTestProfile() {
        return Arrays.stream(environment.getActiveProfiles())
            .anyMatch(profile -> "local".equalsIgnoreCase(profile) || "test".equalsIgnoreCase(profile));
    }

    SecretKey key() {
        return keyFor(secret);
    }

    private SecretKey keyFor(String rawSecret) {
        return Keys.hmacShaKeyFor(rawSecret.getBytes(StandardCharsets.UTF_8));
    }

    String currentKeyId() {
        return keyId(secret);
    }

    private String keyId(String rawSecret) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(rawSecret.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 6);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    public String token(AppUser appUser) {
        Instant now = Instant.now();
        return Jwts.builder()
            .header()
            .keyId(currentKeyId())
            .and()
            .subject(appUser.getUsername())
            .claim("tenantId", appUser.getTenantId())
            .claim("userId", appUser.getId())
            .claim("tokenVersion", appUser.getTokenVersion())
            .issuedAt(Date.from(now))
            .expiration(Date.from(now.plusSeconds(minutes * 60)))
            .signWith(key())
            .compact();
    }

    public Claims parse(String token) {
        try {
            return parseWithKey(token, key());
        } catch (JwtException primaryException) {
            if (previousSecret != null && !previousSecret.isBlank()) {
                return parseWithKey(token, keyFor(previousSecret));
            }
            throw primaryException;
        }
    }

    private Claims parseWithKey(String token, SecretKey signingKey) {
        return Jwts.parser()
            .verifyWith(signingKey)
            .build()
            .parseSignedClaims(token)
            .getPayload();
    }
}
