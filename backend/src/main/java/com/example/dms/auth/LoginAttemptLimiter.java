package com.example.dms.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class LoginAttemptLimiter {

    private static final int CLEANUP_THRESHOLD = 2000;

    private final int maxAttempts;
    private final Duration windowDuration;
    private final Duration lockoutDuration;
    private final Map<String, AttemptState> states = new ConcurrentHashMap<>();

    public LoginAttemptLimiter(
        @Value("${app.auth.login-max-attempts:5}") int maxAttempts,
        @Value("${app.auth.login-window-minutes:15}") long windowMinutes,
        @Value("${app.auth.login-lockout-minutes:15}") long lockoutMinutes
    ) {
        this.maxAttempts = Math.max(maxAttempts, 1);
        this.windowDuration = Duration.ofMinutes(Math.max(windowMinutes, 1));
        this.lockoutDuration = Duration.ofMinutes(Math.max(lockoutMinutes, 1));
    }

    public void checkAllowed(String ipAddress, String tenantCode, String username) {
        Instant now = Instant.now();
        long retryAfter = Math.max(
            remainingLockSeconds(ipKey(ipAddress), now),
            remainingLockSeconds(userKey(tenantCode, username), now)
        );
        if (retryAfter > 0) {
            throw new LoginLockedException(retryAfter);
        }
    }

    public boolean recordFailure(String ipAddress, String tenantCode, String username) {
        Instant now = Instant.now();
        evictExpiredIfNeeded(now);

        boolean ipLocked = recordKeyFailure(ipKey(ipAddress), now);
        boolean userLocked = recordKeyFailure(userKey(tenantCode, username), now);
        return ipLocked || userLocked;
    }

    public void recordSuccess(String ipAddress, String tenantCode, String username) {
        String userKey = userKey(tenantCode, username);
        if (userKey != null) {
            states.remove(userKey);
        }
        String ipKey = ipKey(ipAddress);
        if (ipKey != null) {
            states.remove(ipKey);
        }
    }

    private long remainingLockSeconds(String key, Instant now) {
        if (key == null) {
            return 0L;
        }
        AttemptState state = states.get(key);
        if (state == null || state.lockedUntil() == null || !state.lockedUntil().isAfter(now)) {
            return 0L;
        }
        return Math.max(1L, Duration.between(now, state.lockedUntil()).getSeconds() + 1L);
    }

    private boolean recordKeyFailure(String key, Instant now) {
        if (key == null) {
            return false;
        }
        final boolean[] newlyLocked = {false};
        states.compute(key, (ignored, current) -> {
            if (current == null || (current.lockedUntil() == null && current.windowExpiresAt().isBefore(now))
                || (current.lockedUntil() != null && !current.lockedUntil().isAfter(now))) {
                int count = 1;
                if (count >= maxAttempts) {
                    newlyLocked[0] = true;
                    return new AttemptState(count, now.plus(windowDuration), now.plus(lockoutDuration));
                }
                return new AttemptState(count, now.plus(windowDuration), null);
            }

            if (current.lockedUntil() != null && current.lockedUntil().isAfter(now)) {
                return current;
            }

            int nextCount = current.failures() + 1;
            if (nextCount >= maxAttempts) {
                newlyLocked[0] = true;
                return new AttemptState(nextCount, current.windowExpiresAt(), now.plus(lockoutDuration));
            }
            return new AttemptState(nextCount, current.windowExpiresAt(), null);
        });
        return newlyLocked[0];
    }

    private void evictExpiredIfNeeded(Instant now) {
        if (states.size() <= CLEANUP_THRESHOLD) {
            return;
        }
        states.entrySet().removeIf(entry -> {
            AttemptState state = entry.getValue();
            if (state.lockedUntil() != null) {
                return !state.lockedUntil().isAfter(now);
            }
            return state.windowExpiresAt().isBefore(now);
        });
    }

    private String ipKey(String ipAddress) {
        if (ipAddress == null || ipAddress.isBlank()) {
            return null;
        }
        return "ip:" + ipAddress.trim();
    }

    private String userKey(String tenantCode, String username) {
        if (username == null || username.isBlank()) {
            return null;
        }
        String normalizedTenant = tenantCode == null || tenantCode.isBlank()
            ? "_"
            : tenantCode.trim().toLowerCase(Locale.ROOT);
        return "user:" + normalizedTenant + ":" + username.trim().toLowerCase(Locale.ROOT);
    }

    private record AttemptState(int failures, Instant windowExpiresAt, Instant lockedUntil) {
    }
}
