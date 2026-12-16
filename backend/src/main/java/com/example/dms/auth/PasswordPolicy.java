package com.example.dms.auth;

import com.example.dms.common.BusinessException;
import java.util.Locale;
import java.util.Set;

public final class PasswordPolicy {

    public static final int MIN_LENGTH = 12;

    private static final Set<String> COMMON_PASSWORDS = Set.of(
        "password1234",
        "password12345",
        "123456789012",
        "1234567890123",
        "qwerty123456",
        "admin1234567",
        "welcome12345",
        "letmein12345",
        "iloveyou1234",
        "changeme1234",
        "dmslite12345",
        "demo@2026123",
        "aaaaaaaaaaaa",
        "111111111111",
        "000000000000"
    );

    private PasswordPolicy() {
    }

    public static void validateNewPassword(String newPassword, String username) {
        if (newPassword == null || newPassword.isBlank() || newPassword.length() < MIN_LENGTH) {
            throw new BusinessException("Password must be at least 12 characters");
        }

        String normalized = newPassword.trim().toLowerCase(Locale.ROOT);
        if (username != null && !username.isBlank()) {
            String normalizedUsername = username.trim().toLowerCase(Locale.ROOT);
            if (normalized.equals(normalizedUsername)
                || (normalizedUsername.length() >= 3 && normalized.contains(normalizedUsername))) {
                throw new BusinessException("Password must not contain your username");
            }
        }

        if (COMMON_PASSWORDS.contains(normalized)) {
            throw new BusinessException("Password is too common; choose a stronger password");
        }
    }
}
