package com.example.dms.team;

import com.example.dms.audit.AuditService;
import com.example.dms.auth.PasswordPolicy;
import com.example.dms.auth.RefreshTokenService;
import com.example.dms.common.BusinessException;
import com.example.dms.common.TenantContext;
import com.example.dms.seed.DemoAccessPolicy;
import com.example.dms.seed.DemoProperties;
import com.example.dms.user.AppUser;
import com.example.dms.user.AppUserRepository;
import com.example.dms.user.Permission;
import com.example.dms.user.Role;
import com.example.dms.user.RoleRepository;
import java.security.SecureRandom;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TeamService {

    private static final String OWNER_ROLE = "OWNER";
    private static final String TEMP_PASSWORD_ALPHABET =
        "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%";
    private static final int TEMP_PASSWORD_LENGTH = 14;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final AppUserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final DemoProperties demoProperties;
    private final RefreshTokenService refreshTokenService;

    public TeamService(
        AppUserRepository users,
        RoleRepository roles,
        PasswordEncoder passwordEncoder,
        AuditService auditService,
        DemoProperties demoProperties
    ) {
        this(users, roles, passwordEncoder, auditService, demoProperties, null);
    }

    @Autowired
    public TeamService(
        AppUserRepository users,
        RoleRepository roles,
        PasswordEncoder passwordEncoder,
        AuditService auditService,
        DemoProperties demoProperties,
        RefreshTokenService refreshTokenService
    ) {
        this.users = users;
        this.roles = roles;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
        this.demoProperties = demoProperties;
        this.refreshTokenService = refreshTokenService;
    }

    @Transactional(readOnly = true)
    public List<TeamMemberResponse> listMembers() {
        Long tenantId = TenantContext.tenantRequired();
        return users.findByTenantIdOrderByIdDesc(tenantId)
            .stream()
            .filter(user -> !isRetiredDemoAccount(user))
            .map(this::toResponse)
            .toList();
    }

    @Transactional
    public TeamMemberResponse createMember(TeamMemberCreateRequest request) {
        Long tenantId = TenantContext.tenantRequired();
        String username = normalizeUsername(request.username());
        ensureUsernameAvailable(tenantId, username, null);
        PasswordPolicy.validateNewPassword(request.password(), username);

        AppUser user = AppUser.builder()
            .username(username)
            .fullName(request.fullName().trim())
            .passwordHash(passwordEncoder.encode(request.password()))
            .tenantId(tenantId)
            .active(request.active())
            .mustChangePassword(true)
            .tokenVersion(0L)
            .roles(resolveAssignableRoles(request.roles()))
            .build();

        AppUser savedUser = users.save(user);
        auditService.log("TEAM_MEMBER_CREATED", "AppUser", savedUser.getId(), savedUser.getUsername());
        return toResponse(savedUser);
    }

    @Transactional
    public TeamMemberResponse updateMember(Long userId, TeamMemberUpdateRequest request) {
        Long tenantId = TenantContext.tenantRequired();
        AppUser user = findTenantMember(userId);
        ensureManageableStaff(user);

        String username = normalizeUsername(request.username());
        ensureUsernameAvailable(tenantId, username, user.getId());

        Set<Role> nextRoles = resolveAssignableRoles(request.roles());
        boolean rolesChanged = !roleNames(user.getRoles()).equals(roleNames(nextRoles));
        boolean activeChanged = user.isActive() != request.active();
        boolean passwordChanged = false;

        user.setUsername(username);
        user.setFullName(request.fullName().trim());
        user.setActive(request.active());
        user.setRoles(nextRoles);
        if (request.password() != null) {
            if (request.password().isBlank()) {
                throw new BusinessException("Password cannot be blank");
            }
            PasswordPolicy.validateNewPassword(request.password(), username);
            user.setPasswordHash(passwordEncoder.encode(request.password()));
            user.setMustChangePassword(true);
            passwordChanged = true;
        }

        if (rolesChanged || activeChanged || passwordChanged) {
            user.setTokenVersion(user.getTokenVersion() + 1);
            revokeRefreshTokens(user.getId());
        }

        AppUser savedUser = users.save(user);
        auditService.log("TEAM_MEMBER_UPDATED", "AppUser", savedUser.getId(), savedUser.getUsername());
        return toResponse(savedUser);
    }

    @Transactional
    public TeamMemberResponse deactivateMember(Long userId) {
        AppUser user = findTenantMember(userId);
        ensureManageableStaff(user);
        user.setActive(false);
        user.setTokenVersion(user.getTokenVersion() + 1);
        revokeRefreshTokens(user.getId());

        AppUser savedUser = users.save(user);
        auditService.log("TEAM_MEMBER_DEACTIVATED", "AppUser", savedUser.getId(), savedUser.getUsername());
        return toResponse(savedUser);
    }

    @Transactional
    public ResetPasswordResponse resetMemberPassword(Long userId) {
        AppUser user = findTenantMember(userId);
        ensureManageableStaff(user);

        String temporaryPassword = generateTemporaryPassword();
        user.setPasswordHash(passwordEncoder.encode(temporaryPassword));
        user.setMustChangePassword(true);
        user.setTokenVersion(user.getTokenVersion() + 1);
        revokeRefreshTokens(user.getId());

        AppUser savedUser = users.save(user);
        auditService.log("TEAM_MEMBER_PASSWORD_RESET", "AppUser", savedUser.getId(), savedUser.getUsername());
        return new ResetPasswordResponse(savedUser.getId(), savedUser.getUsername(), temporaryPassword);
    }

    private void revokeRefreshTokens(Long userId) {
        if (refreshTokenService != null) {
            refreshTokenService.revokeAllForUser(userId);
        }
    }

    private String generateTemporaryPassword() {
        StringBuilder sb = new StringBuilder(TEMP_PASSWORD_LENGTH);
        for (int i = 0; i < TEMP_PASSWORD_LENGTH; i++) {
            sb.append(TEMP_PASSWORD_ALPHABET.charAt(SECURE_RANDOM.nextInt(TEMP_PASSWORD_ALPHABET.length())));
        }
        return sb.toString();
    }

    private Set<String> roleNames(Set<Role> roleSet) {
        return roleSet.stream().map(Role::getName).collect(Collectors.toSet());
    }

    private AppUser findTenantMember(Long userId) {
        return users.findByIdAndTenantId(userId, TenantContext.tenantRequired())
            .orElseThrow(() -> new BusinessException("Team member not found"));
    }

    private void ensureManageableStaff(AppUser user) {
        if (isProtectedDemoAccount(user)) {
            throw new BusinessException("Demo accounts are protected while demo mode is enabled");
        }

        if (Objects.equals(user.getId(), TenantContext.user())) {
            throw new BusinessException("You cannot change your own access from Team Management");
        }

        if (isOwner(user)) {
            throw new BusinessException("Owner access cannot be changed from Team Management");
        }
    }

    private boolean isManageableStaff(AppUser user) {
        return !isProtectedDemoAccount(user)
            && !Objects.equals(user.getId(), TenantContext.user())
            && !isOwner(user);
    }

    private boolean isProtectedDemoAccount(AppUser user) {
        return demoProperties.isEnabled()
            && DemoAccessPolicy.isProtectedUsername(user.getUsername());
    }

    private boolean isRetiredDemoAccount(AppUser user) {
        return demoProperties.isEnabled()
            && DemoAccessPolicy.isRetiredDemoUsername(user.getUsername());
    }

    private boolean isOwner(AppUser user) {
        return user.getRoles()
            .stream()
            .map(Role::getName)
            .anyMatch(OWNER_ROLE::equals);
    }

    private Set<Role> resolveAssignableRoles(Set<String> roleNames) {
        Long tenantId = TenantContext.tenantRequired();
        Set<String> normalizedRoleNames = roleNames.stream()
            .map(roleName -> roleName.trim().toLowerCase(Locale.ROOT))
            .filter(roleName -> !roleName.isBlank())
            .collect(Collectors.toSet());

        if (normalizedRoleNames.isEmpty()) {
            throw new BusinessException("At least one role is required");
        }

        Map<String, Role> visibleRoles = roles.findVisibleRoles(tenantId)
            .stream()
            .filter(role -> !OWNER_ROLE.equals(role.getName()))
            .filter(role -> !demoProperties.isEnabled()
                || !role.isSystemRole()
                || !DemoAccessPolicy.isHiddenDemoSystemRole(role.getName()))
            .collect(Collectors.toMap(
                role -> role.getName().toLowerCase(Locale.ROOT),
                Function.identity()
            ));

        if (!visibleRoles.keySet().containsAll(normalizedRoleNames)) {
            throw new BusinessException("Only visible staff roles can be assigned from Team Management");
        }

        return normalizedRoleNames.stream()
            .map(visibleRoles::get)
            .collect(Collectors.toCollection(HashSet::new));
    }

    private void ensureUsernameAvailable(Long tenantId, String username, Long currentUserId) {
        users.findByTenantIdAndUsernameIgnoreCase(tenantId, username)
            .filter(existing -> currentUserId == null || !existing.getId().equals(currentUserId))
            .ifPresent(existing -> {
                throw new BusinessException("Username is not available");
            });
    }

    private String normalizeUsername(String username) {
        return username.trim().toLowerCase(Locale.ROOT);
    }

    private TeamMemberResponse toResponse(AppUser user) {
        List<String> roleNames = user.getRoles()
            .stream()
            .map(Role::getName)
            .sorted()
            .toList();
        List<String> permissionNames = user.getRoles()
            .stream()
            .flatMap(role -> role.getPermissions().stream())
            .map(Permission::getName)
            .distinct()
            .sorted(Comparator.naturalOrder())
            .toList();

        return new TeamMemberResponse(
            user.getId(),
            user.getUsername(),
            user.getFullName(),
            user.isActive(),
            roleNames,
            permissionNames,
            isManageableStaff(user)
        );
    }
}
