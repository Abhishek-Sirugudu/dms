package com.example.dms.auth;

import com.example.dms.audit.AuditService;
import com.example.dms.common.BusinessException;
import com.example.dms.tenant.Tenant;
import com.example.dms.tenant.TenantRepository;
import com.example.dms.user.AppUser;
import com.example.dms.user.AppUserRepository;
import com.example.dms.user.Permission;
import com.example.dms.user.Role;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthSessionService {

    private final AppUserRepository appUserRepository;
    private final TenantRepository tenantRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final LoginAttemptLimiter loginAttemptLimiter;
    private final AuditService auditService;

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public AuthenticatedSession login(
        String tenantCode,
        String username,
        String password,
        String ipAddress,
        String userAgent
    ) {
        String normalizedUsername = username == null ? "" : username.trim();
        loginAttemptLimiter.checkAllowed(ipAddress, tenantCode, normalizedUsername);

        Tenant tenant = resolveTenant(tenantCode);
        if (tenant == null || !tenant.isActive()) {
            loginAttemptLimiter.recordFailure(ipAddress, tenantCode, normalizedUsername);
            throw new BadCredentialsException("Bad credentials");
        }

        AppUser appUser = appUserRepository
            .findByTenantIdAndUsernameIgnoreCase(tenant.getId(), normalizedUsername)
            .orElse(null);

        if (appUser == null
            || !appUser.isActive()
            || !passwordEncoder.matches(password, appUser.getPasswordHash())) {
            boolean locked = loginAttemptLimiter.recordFailure(
                ipAddress,
                tenant.getTenantCode(),
                normalizedUsername
            );
            auditService.log(
                tenant.getId(),
                appUser != null ? appUser.getId() : 0L,
                locked ? "LOGIN_LOCKED" : "LOGIN_FAILED",
                "AppUser",
                appUser != null ? appUser.getId() : null,
                normalizedUsername,
                ipAddress,
                userAgent
            );
            throw new BadCredentialsException("Bad credentials");
        }

        loginAttemptLimiter.recordSuccess(ipAddress, tenant.getTenantCode(), normalizedUsername);
        auditService.log(
            tenant.getId(),
            appUser.getId(),
            "LOGIN_SUCCESS",
            "AppUser",
            appUser.getId(),
            appUser.getUsername(),
            ipAddress,
            userAgent
        );

        String refreshToken = refreshTokenService.issue(appUser, ipAddress, userAgent);
        return new AuthenticatedSession(
            jwtService.token(appUser),
            refreshToken,
            toSession(appUser, tenant)
        );
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public AuthenticatedSession refresh(String rawRefreshToken, String ipAddress, String userAgent) {
        RefreshTokenService.RotationResult rotated = refreshTokenService.rotate(
            rawRefreshToken,
            ipAddress,
            userAgent
        );
        AppUser user = rotated.user();
        Tenant tenant = tenantRepository.findById(user.getTenantId())
            .filter(Tenant::isActive)
            .orElseThrow(() -> new BadCredentialsException("Tenant inactive"));

        return new AuthenticatedSession(
            jwtService.token(user),
            rotated.refreshToken(),
            toSession(user, tenant)
        );
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        refreshTokenService.revoke(rawRefreshToken);
    }

    @Transactional(readOnly = true)
    public Session currentSession(Long tenantId, String username) {
        AppUser appUser = appUserRepository
            .findByTenantIdAndUsernameIgnoreCase(tenantId, username)
            .orElseThrow();
        Tenant tenant = tenantRepository.findById(tenantId).orElse(null);
        return toSession(appUser, tenant);
    }

    @Transactional
    public AuthenticatedSession changePassword(
        Long tenantId,
        Long userId,
        String currentPassword,
        String newPassword,
        String ipAddress,
        String userAgent
    ) {
        AppUser appUser = appUserRepository.findByIdAndTenantId(userId, tenantId)
            .orElseThrow(() -> new BusinessException("Current user not found"));

        if (!passwordEncoder.matches(currentPassword, appUser.getPasswordHash())) {
            throw new BusinessException("Current password is incorrect");
        }

        if (passwordEncoder.matches(newPassword, appUser.getPasswordHash())) {
            throw new BusinessException("New password must differ from current password");
        }

        PasswordPolicy.validateNewPassword(newPassword, appUser.getUsername());

        appUser.setPasswordHash(passwordEncoder.encode(newPassword));
        appUser.setMustChangePassword(false);
        appUser.setTokenVersion(appUser.getTokenVersion() + 1);
        appUserRepository.save(appUser);

        refreshTokenService.revokeAllForUser(appUser.getId());
        auditService.log(
            tenantId,
            appUser.getId(),
            "PASSWORD_CHANGED",
            "AppUser",
            appUser.getId(),
            appUser.getUsername(),
            ipAddress,
            userAgent
        );

        Tenant tenant = tenantRepository.findById(tenantId).orElse(null);
        String refreshToken = refreshTokenService.issue(appUser, ipAddress, userAgent);
        return new AuthenticatedSession(
            jwtService.token(appUser),
            refreshToken,
            toSession(appUser, tenant)
        );
    }

    private Tenant resolveTenant(String tenantCode) {
        if (tenantCode != null && !tenantCode.isBlank()) {
            return tenantRepository.findByTenantCodeIgnoreCase(tenantCode.trim()).orElse(null);
        }
        if (tenantRepository.count() == 1) {
            return tenantRepository.findAll().stream().findFirst().orElse(null);
        }
        return null;
    }

    private Session toSession(AppUser appUser, Tenant tenant) {
        List<String> roles = appUser.getRoles()
            .stream()
            .map(Role::getName)
            .distinct()
            .sorted()
            .toList();
        List<String> permissions = appUser.getRoles()
            .stream()
            .flatMap(role -> role.getPermissions().stream())
            .map(Permission::getName)
            .distinct()
            .sorted()
            .toList();

        return new Session(
            appUser.getId(),
            appUser.getTenantId(),
            tenant != null ? tenant.getTenantCode() : null,
            appUser.getUsername(),
            appUser.getFullName(),
            roles,
            permissions,
            appUser.isMustChangePassword()
        );
    }

    public record Session(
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

    public record AuthenticatedSession(
        String accessToken,
        String refreshToken,
        Session session
    ) {
    }
}
