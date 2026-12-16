package com.example.dms.seed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.dms.common.code.BusinessCodeService;
import com.example.dms.customer.CustomerRepository;
import com.example.dms.inventory.InventoryService;
import com.example.dms.product.ProductRepository;
import com.example.dms.tenant.Tenant;
import com.example.dms.tenant.TenantRepository;
import com.example.dms.user.AppUser;
import com.example.dms.user.AppUserRepository;
import com.example.dms.user.Role;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class BootstrapAndDemoGuardTest {

    @Test
    void bootstrapFailsWhenTenantsEmptyDemoOffAndVariablesMissing() {
        TenantRepository tenants = mock(TenantRepository.class);
        when(tenants.count()).thenReturn(0L);
        DemoProperties demo = new DemoProperties();
        demo.setEnabled(false);

        BootstrapRunner runner = new BootstrapRunner(
            tenants,
            mock(AppUserRepository.class),
            new BCryptPasswordEncoder(),
            demo,
            new BootstrapProperties(),
            mock(SystemRoleProvisioner.class),
            mock(DemoWarehouseSeeder.class)
        );

        assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("APP_BOOTSTRAP_TENANT_NAME");
    }

    @Test
    void bootstrapCreatesTenantWarehouseAndMustChangePasswordOwnerIdempotently() {
        TenantRepository tenants = mock(TenantRepository.class);
        when(tenants.count()).thenReturn(0L, 1L);
        when(tenants.save(any(Tenant.class))).thenAnswer(inv -> {
            Tenant t = inv.getArgument(0);
            t.setId(10L);
            return t;
        });

        AppUserRepository users = mock(AppUserRepository.class);
        when(users.findByUsername("admin")).thenReturn(Optional.empty());

        Role ownerRole = Role.builder().id(1L).name("OWNER").systemRole(true).build();
        SystemRoleProvisioner roleProvisioner = mock(SystemRoleProvisioner.class);
        when(roleProvisioner.ensureSystemRoles())
            .thenReturn(new SystemRoleProvisioner.SystemRoles(ownerRole, ownerRole, ownerRole));

        DemoWarehouseSeeder warehouseSeeder = mock(DemoWarehouseSeeder.class);
        PasswordEncoder encoder = new BCryptPasswordEncoder();
        DemoProperties demo = new DemoProperties();
        demo.setEnabled(false);

        BootstrapProperties props = new BootstrapProperties();
        props.setTenantName("Acme Distribution");
        props.setOwnerUsername("Admin");
        props.setOwnerPassword("InitialSecret#2026");

        BootstrapRunner runner = new BootstrapRunner(
            tenants,
            users,
            encoder,
            demo,
            props,
            roleProvisioner,
            warehouseSeeder
        );

        runner.run(new DefaultApplicationArguments());
        runner.run(new DefaultApplicationArguments());

        verify(tenants).save(any(Tenant.class));
        verify(warehouseSeeder).ensureWarehouse(10L);

        ArgumentCaptor<AppUser> userCaptor = ArgumentCaptor.forClass(AppUser.class);
        verify(users).save(userCaptor.capture());
        AppUser savedOwner = userCaptor.getValue();
        assertThat(savedOwner.getUsername()).isEqualTo("admin");
        assertThat(savedOwner.getTenantId()).isEqualTo(10L);
        assertThat(savedOwner.isMustChangePassword()).isTrue();
        assertThat(encoder.matches("InitialSecret#2026", savedOwner.getPasswordHash())).isTrue();
    }

    @Test
    void seedDataRunnerRefusesDemoModeInProdOrDocker() {
        DemoProperties demo = new DemoProperties();
        demo.setEnabled(true);
        demo.setPassword("Demo@2026");

        SystemRoleProvisioner roleProvisioner = mock(SystemRoleProvisioner.class);
        when(roleProvisioner.ensureSystemRoles())
            .thenReturn(new SystemRoleProvisioner.SystemRoles(new Role(), new Role(), new Role()));

        SeedDataRunner prodRunner = new SeedDataRunner(
            mock(TenantRepository.class),
            mock(AppUserRepository.class),
            new BCryptPasswordEncoder(),
            mock(ProductRepository.class),
            mock(BusinessCodeService.class),
            mock(CustomerRepository.class),
            mock(InventoryService.class),
            mock(DemoWarehouseSeeder.class),
            demo,
            roleProvisioner,
            new MockEnvironment().withProperty("spring.profiles.active", "prod")
        );

        assertThatThrownBy(prodRunner::run)
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("Demo mode is only allowed under 'local' or 'demo' profiles");
    }

    @Test
    void seedDataRunnerDoesNotOverwriteExistingDemoUserPassword() {
        DemoProperties demo = new DemoProperties();
        demo.setEnabled(true);
        demo.setPassword("NewPassword@2026");

        Tenant tenant = Tenant.builder().id(1L).name("Demo Distributor").active(true).build();
        TenantRepository tenants = mock(TenantRepository.class);
        when(tenants.findAll()).thenReturn(List.of(tenant));

        AppUser existingOwner = AppUser.builder().id(1L).username("owner").passwordHash("original-hash").tenantId(1L).active(true).build();
        AppUser existingSales = AppUser.builder().id(2L).username("sale").passwordHash("original-sales-hash").tenantId(1L).active(true).build();
        AppUser existingAccountant = AppUser.builder().id(3L).username("accountant").passwordHash("original-acc-hash").tenantId(1L).active(true).build();
        AppUserRepository users = mock(AppUserRepository.class);
        when(users.findByTenantIdAndUsernameIgnoreCase(1L, "owner")).thenReturn(Optional.of(existingOwner));
        when(users.findByTenantIdAndUsernameIgnoreCase(1L, "sale")).thenReturn(Optional.of(existingSales));
        when(users.findByTenantIdAndUsernameIgnoreCase(1L, "accountant")).thenReturn(Optional.of(existingAccountant));
        when(users.findByTenantIdAndUsernameIgnoreCase(1L, "warehouse")).thenReturn(Optional.empty());

        ProductRepository products = mock(ProductRepository.class);
        when(products.countByTenantIdAndDeletedAtIsNull(1L)).thenReturn(1L);

        SystemRoleProvisioner roleProvisioner = mock(SystemRoleProvisioner.class);
        when(roleProvisioner.ensureSystemRoles())
            .thenReturn(new SystemRoleProvisioner.SystemRoles(new Role(), new Role(), new Role()));

        SeedDataRunner localRunner = new SeedDataRunner(
            tenants,
            users,
            new BCryptPasswordEncoder(),
            products,
            mock(BusinessCodeService.class),
            mock(CustomerRepository.class),
            mock(InventoryService.class),
            mock(DemoWarehouseSeeder.class),
            demo,
            roleProvisioner,
            new MockEnvironment().withProperty("spring.profiles.active", "local")
        );

        localRunner.run();

        verify(users, never()).save(any(AppUser.class));
        assertThat(existingOwner.getPasswordHash()).isEqualTo("original-hash");
    }
}
