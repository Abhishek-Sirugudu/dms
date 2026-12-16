package com.example.dms.seed;

import com.example.dms.tenant.Tenant;
import com.example.dms.tenant.TenantRepository;
import com.example.dms.user.AppUser;
import com.example.dms.user.AppUserRepository;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Order(1)
@RequiredArgsConstructor
public class BootstrapRunner implements ApplicationRunner {

    private final TenantRepository tenants;
    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final DemoProperties demoProperties;
    private final BootstrapProperties bootstrapProperties;
    private final SystemRoleProvisioner systemRoleProvisioner;
    private final DemoWarehouseSeeder warehouseSeeder;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (demoProperties.isEnabled()) {
            return;
        }

        if (tenants.count() > 0) {
            return;
        }

        String tenantName = trimToNull(bootstrapProperties.getTenantName());
        String ownerUsername = trimToNull(bootstrapProperties.getOwnerUsername());
        String ownerPassword = bootstrapProperties.getOwnerPassword();

        if (tenantName == null || ownerUsername == null || ownerPassword == null || ownerPassword.isBlank()) {
            throw new IllegalStateException(
                "Cannot bootstrap initial tenant: APP_BOOTSTRAP_TENANT_NAME, APP_BOOTSTRAP_OWNER_USERNAME, "
                    + "and APP_BOOTSTRAP_OWNER_PASSWORD must all be set when tenants table is empty and demo mode is disabled."
            );
        }

        SystemRoleProvisioner.SystemRoles systemRoles = systemRoleProvisioner.ensureSystemRoles();

        Tenant tenant = tenants.save(
            Tenant.builder()
                .name(tenantName)
                .tenantCode(resolveTenantCode(bootstrapProperties.getTenantCode(), tenantName))
                .active(true)
                .build()
        );
        warehouseSeeder.ensureWarehouse(tenant.getId());

        String normalizedUsername = ownerUsername.toLowerCase(Locale.ROOT);
        if (users.findByTenantIdAndUsernameIgnoreCase(tenant.getId(), normalizedUsername).isEmpty()) {
            users.save(
                AppUser.builder()
                    .tenantId(tenant.getId())
                    .username(normalizedUsername)
                    .fullName(tenantName + " Owner")
                    .passwordHash(passwordEncoder.encode(ownerPassword))
                    .active(true)
                    .mustChangePassword(true)
                    .roles(new HashSet<>(Set.of(systemRoles.ownerRole())))
                    .build()
            );
        }
    }

    private String resolveTenantCode(String configuredCode, String tenantName) {
        String trimmed = trimToNull(configuredCode);
        if (trimmed != null) {
            return trimmed.toLowerCase(Locale.ROOT);
        }
        String slug = tenantName.toLowerCase(Locale.ROOT)
            .replaceAll("[^a-z0-9]+", "-")
            .replaceAll("(^-|-$)", "");
        return slug.isBlank() ? "default" : slug;
    }

    private String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
