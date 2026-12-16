package com.example.dms.team;

public record ResetPasswordResponse(
    Long userId,
    String username,
    String temporaryPassword
) {
}
