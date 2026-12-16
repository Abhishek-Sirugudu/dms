package com.example.dms.auth;

import com.example.dms.common.ApiResponse;
import com.example.dms.common.TenantContext;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthSessionService authSessionService;

    @Value("${app.auth.refresh-cookie-name:dms_refresh_token}")
    private String refreshCookieName;

    @Value("${app.auth.refresh-cookie-secure:true}")
    private boolean refreshCookieSecure;

    @Value("${app.jwt.refresh-days:14}")
    private long refreshDays;

    public record LoginRequest(
        String tenantCode,
        @NotBlank String username,
        @NotBlank String password
    ) {
    }

    public record ChangePasswordRequest(
        @NotBlank String currentPassword,
        @NotBlank String newPassword
    ) {
    }

    public record SessionResponse(
        Long userId,
        Long tenantId,
        String tenantCode,
        String username,
        String fullName,
        List<String> roles,
        List<String> permissions,
        boolean mustChangePassword
    ) {
    }

    public record AuthResponse(
        String accessToken,
        Long userId,
        Long tenantId,
        String tenantCode,
        String username,
        String fullName,
        List<String> roles,
        List<String> permissions,
        boolean mustChangePassword
    ) {
    }

    @PostMapping("/login")
    public ApiResponse<AuthResponse> login(
        @Valid @RequestBody LoginRequest request,
        HttpServletRequest httpRequest,
        HttpServletResponse httpResponse
    ) {
        AuthSessionService.AuthenticatedSession authenticated = authSessionService.login(
            request.tenantCode(),
            request.username(),
            request.password(),
            clientIp(httpRequest),
            userAgent(httpRequest)
        );
        writeRefreshCookie(httpResponse, authenticated.refreshToken());
        return ApiResponse.ok(toAuthResponse(authenticated));
    }

    @PostMapping("/refresh")
    public ApiResponse<AuthResponse> refresh(
        HttpServletRequest httpRequest,
        HttpServletResponse httpResponse
    ) {
        String rawRefreshToken = readRefreshCookie(httpRequest);
        AuthSessionService.AuthenticatedSession authenticated = authSessionService.refresh(
            rawRefreshToken,
            clientIp(httpRequest),
            userAgent(httpRequest)
        );
        writeRefreshCookie(httpResponse, authenticated.refreshToken());
        return ApiResponse.ok(toAuthResponse(authenticated));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(
        HttpServletRequest httpRequest,
        HttpServletResponse httpResponse
    ) {
        authSessionService.logout(readRefreshCookie(httpRequest));
        clearRefreshCookie(httpResponse);
        return ApiResponse.ok(null);
    }

    @PostMapping("/change-password")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<AuthResponse> changePassword(
        @Valid @RequestBody ChangePasswordRequest request,
        HttpServletRequest httpRequest,
        HttpServletResponse httpResponse
    ) {
        AuthSessionService.AuthenticatedSession authenticated = authSessionService.changePassword(
            TenantContext.tenantRequired(),
            TenantContext.userOrZero(),
            request.currentPassword(),
            request.newPassword(),
            clientIp(httpRequest),
            userAgent(httpRequest)
        );
        writeRefreshCookie(httpResponse, authenticated.refreshToken());
        return ApiResponse.ok(toAuthResponse(authenticated));
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<SessionResponse> currentSession(Authentication authentication) {
        AuthSessionService.Session session = authSessionService.currentSession(
            TenantContext.tenantRequired(),
            authentication.getName()
        );
        return ApiResponse.ok(
            new SessionResponse(
                session.userId(),
                session.tenantId(),
                session.tenantCode(),
                session.username(),
                session.fullName(),
                session.roles(),
                session.permissions(),
                session.mustChangePassword()
            )
        );
    }

    private AuthResponse toAuthResponse(AuthSessionService.AuthenticatedSession authenticated) {
        AuthSessionService.Session session = authenticated.session();
        return new AuthResponse(
            authenticated.accessToken(),
            session.userId(),
            session.tenantId(),
            session.tenantCode(),
            session.username(),
            session.fullName(),
            session.roles(),
            session.permissions(),
            session.mustChangePassword()
        );
    }

    private void writeRefreshCookie(HttpServletResponse response, String token) {
        ResponseCookie cookie = ResponseCookie.from(refreshCookieName, token)
            .httpOnly(true)
            .secure(refreshCookieSecure)
            .sameSite("Lax")
            .path("/api/auth")
            .maxAge(Duration.ofDays(Math.max(refreshDays, 1)))
            .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void clearRefreshCookie(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from(refreshCookieName, "")
            .httpOnly(true)
            .secure(refreshCookieSecure)
            .sameSite("Lax")
            .path("/api/auth")
            .maxAge(0)
            .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private String readRefreshCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        return Arrays.stream(cookies)
            .filter(cookie -> refreshCookieName.equals(cookie.getName()))
            .map(Cookie::getValue)
            .findFirst()
            .orElse(null);
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private String userAgent(HttpServletRequest request) {
        return request.getHeader(HttpHeaders.USER_AGENT);
    }
}
