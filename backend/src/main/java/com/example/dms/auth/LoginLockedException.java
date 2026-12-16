package com.example.dms.auth;

public class LoginLockedException extends RuntimeException {

    private final long retryAfterSeconds;

    public LoginLockedException(long retryAfterSeconds) {
        super("Too many failed login attempts. Please try again later.");
        this.retryAfterSeconds = Math.max(retryAfterSeconds, 1L);
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
