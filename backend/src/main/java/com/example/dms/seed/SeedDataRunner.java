package com.example.dms.seed;

import com.example.dms.common.code.BusinessCodeService;
import com.example.dms.common.code.BusinessCodeType;
import com.example.dms.customer.Customer;
import com.example.dms.customer.CustomerRepository;
import com.example.dms.inventory.InventoryService;
import com.example.dms.product.Product;
import com.example.dms.product.ProductRepository;
import com.example.dms.tenant.Tenant;
import com.example.dms.tenant.TenantRepository;
import com.example.dms.user.AppUser;
import com.example.dms.user.AppUserRepository;
import com.example.dms.user.Role;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class SeedDataRunner implements CommandLineRunner {

    private final TenantRepository tenants;
    private final AppUserRepository users;
    private final PasswordEncoder encoder;
    private final ProductRepository products;
    private final BusinessCodeService businessCodeService;
    private final CustomerRepository customers;
    private final InventoryService inventory;
    private final DemoWarehouseSeeder warehouseSeeder;
    private final DemoProperties demoProperties;
    private final SystemRoleProvisioner systemRoleProvisioner;
    private final Environment environment;

    @Override
    @Transactional
    public void run(String... args) {
        SystemRoleProvisioner.SystemRoles systemRoles = systemRoleProvisioner.ensureSystemRoles();

        if (!demoProperties.isEnabled()) {
            return;
        }

        validateDemoEnvironment();

        Tenant tenant = tenants.findAll()
            .stream()
            .findFirst()
            .orElseGet(() -> tenants.save(
                Tenant.builder()
                    .name("Demo Distributor")
                    .tenantCode("demo")
                    .active(true)
                    .build()
            ));

        ensureDemoUser(DemoAccessPolicy.OWNER_USERNAME, "Owner", tenant.getId(), systemRoles.ownerRole());
        ensureDemoUser(DemoAccessPolicy.SALES_USERNAME, "Sales", tenant.getId(), systemRoles.salesRole());
        ensureDemoUser(DemoAccessPolicy.ACCOUNTANT_USERNAME, "Accountant", tenant.getId(), systemRoles.accountantRole());
        retireLegacyWarehouseDemoUser(tenant.getId());

        Long warehouseId = warehouseSeeder.ensureWarehouse(tenant.getId());
        seedBusinessData(tenant.getId(), warehouseId);
    }

    private void validateDemoEnvironment() {
        Set<String> activeProfiles = Set.copyOf(Arrays.asList(environment.getActiveProfiles()));
        boolean forbiddenProfile = activeProfiles.stream()
            .anyMatch(profile -> "docker".equalsIgnoreCase(profile) || "prod".equalsIgnoreCase(profile));
        boolean allowedProfile = activeProfiles.stream()
            .anyMatch(profile -> "local".equalsIgnoreCase(profile) || "demo".equalsIgnoreCase(profile));

        if (forbiddenProfile || !allowedProfile) {
            throw new IllegalStateException(
                "Demo mode is only allowed under 'local' or 'demo' profiles and is forbidden under 'docker' or 'prod'."
            );
        }

        if (demoProperties.getPassword() == null || demoProperties.getPassword().isBlank()) {
            throw new IllegalStateException("APP_DEMO_PASSWORD must be set when demo mode is enabled.");
        }
    }

    private void retireLegacyWarehouseDemoUser(Long tenantId) {
        users.findByTenantIdAndUsernameIgnoreCase(tenantId, DemoAccessPolicy.RETIRED_WAREHOUSE_USERNAME)
            .filter(AppUser::isActive)
            .ifPresent(user -> {
                user.setActive(false);
                users.save(user);
            });
    }

    private void ensureDemoUser(String username, String fullName, Long tenantId, Role role) {
        AppUser existing = users.findByTenantIdAndUsernameIgnoreCase(tenantId, username).orElse(null);
        if (existing != null) {
            return;
        }

        users.save(
            AppUser.builder()
                .username(username)
                .passwordHash(encoder.encode(demoProperties.getPassword()))
                .fullName(fullName)
                .tenantId(tenantId)
                .active(true)
                .roles(new HashSet<>(Set.of(role)))
                .build()
        );
    }

    private void seedBusinessData(Long tenantId, Long warehouseId) {
        if (products.countByTenantIdAndDeletedAtIsNull(tenantId) > 0
            || customers.countByTenantIdAndDeletedAtIsNull(tenantId) > 0) {
            return;
        }

        Product firstProduct = products.save(
            Product.builder()
                .tenantId(tenantId)
                .name("Nước suối thùng 24 chai")
                .sku(businessCodeService.next(BusinessCodeType.PRODUCT, tenantId))
                .costPrice(new BigDecimal("65000"))
                .sellingPrice(new BigDecimal("80000"))
                .minStock(10)
                .active(true)
                .build()
        );

        Product secondProduct = products.save(
            Product.builder()
                .tenantId(tenantId)
                .name("Trà xanh thùng 24 chai")
                .sku(businessCodeService.next(BusinessCodeType.PRODUCT, tenantId))
                .costPrice(new BigDecimal("120000"))
                .sellingPrice(new BigDecimal("150000"))
                .minStock(8)
                .active(true)
                .build()
        );

        inventory.increase(
            tenantId,
            warehouseId,
            firstProduct.getId(),
            50,
            "ADJUSTMENT",
            null,
            "Seed stock"
        );
        inventory.increase(
            tenantId,
            warehouseId,
            secondProduct.getId(),
            30,
            "ADJUSTMENT",
            null,
            "Seed stock"
        );

        customers.save(
            Customer.builder()
                .tenantId(tenantId)
                .name("Tạp hóa Cô Lan")
                .phone("0909000001")
                .address("Quận 1")
                .creditLimit(new BigDecimal("20000000"))
                .paymentTermDays(14)
                .active(true)
                .build()
        );
    }
}
