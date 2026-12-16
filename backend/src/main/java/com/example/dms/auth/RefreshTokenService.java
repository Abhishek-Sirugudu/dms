package com.example.dms.auth;

import com.example.dms.user.AppUser;
import com.example.dms.user.AppUserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private static final int TOKEN_BYTES = 32;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final RefreshTokenRepository refreshTokenRepository;
    private final AppUserRepository appUserRepository;

    @Value("${app.jwt.refresh-days:14}")
    private long refreshDays;

    @Transactional
    public String issue(AppUser user, String ipAddress, String userAgent) {
        String rawToken = generateRawToken();
        Instant now = Instant.now();
        refreshTokenRepository.save(
            RefreshToken.builder()
                .userId(user.getId())
                .tenantId(user.getTenantId())
                .tokenHash(hashToken(rawToken))
                .expiresAt(now.plus(Duration.ofDays(Math.max(refreshDays, 1))))
                .createdAt(now)
                .ip(truncate(ipAddress, 64))
                .userAgent(truncate(userAgent, 512))
                .build()
        );
        return rawToken;
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public RotationResult rotate(String rawToken, String ipAddress, String userAgent) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new BadCredentialsException("Missing refresh token");
        }

        RefreshToken existing = refreshTokenRepository.findByTokenHash(hashToken(rawToken))
            .orElseThrow(() -> new BadCredentialsException("Invalid refresh token"));

        Instant now = Instant.now();
        if (existing.isRevoked()) {
            // Reuse of a revoked refresh token indicates theft; revoke the entire active chain for this user.
            refreshTokenRepository.revokeAllActiveByUserId(existing.getUserId(), now);
            appUserRepository.findById(existing.getUserId()).ifPresent(user -> {
                user.setTokenVersion(user.getTokenVersion() + 1);
                appUserRepository.save(user);
            });
            throw new BadCredentialsException("Refresh token reuse detected");
        }

        if (existing.isExpired(now)) {
            existing.setRevokedAt(now);
            refreshTokenRepository.save(existing);
            throw new BadCredentialsException("Refresh token expired");
        }

        AppUser user = appUserRepository.findById(existing.getUserId())
            .filter(AppUser::isActive)
            .filter(candidate -> candidate.getTenantId() != null)
            .orElseThrow(() -> new BadCredentialsException("User is inactive"));

        String nextRawToken = generateRawToken();
        RefreshToken replacement = refreshTokenRepository.save(
            RefreshToken.builder()
                .userId(user.getId())
                .tenantId(user.getTenantId())
                .tokenHash(hashToken(nextRawToken))
                .expiresAt(now.plus(Duration.ofDays(Math.max(refreshDays, 1))))
                .createdAt(now)
                .ip(truncate(ipAddress, 64))
                .userAgent(truncate(userAgent, 512))
                .build()
        );

        existing.setRevokedAt(now);
        existing.setReplacedBy(replacement.getId());
        refreshTokenRepository.save(existing);

        return new RotationResult(user, nextRawToken);
    }

    @Transactional
    public void revoke(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        refreshTokenRepository.findByTokenHash(hashToken(rawToken))
            .filter(token -> !token.isRevoked())
            .ifPresent(token -> {
                token.setRevokedAt(Instant.now());
                refreshTokenRepository.save(token);
            });
    }

    @Transactional
    public void revokeAllForUser(Long userId) {
        if (userId != null) {
            refreshTokenRepository.revokeAllActiveByUserId(userId, Instant.now());
        }
    }

    private String generateRawToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    String hashToken(String rawToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
    }

    public record RotationResult(AppUser user, String refreshToken) {
    }
}
