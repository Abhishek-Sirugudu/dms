package com.example.dms.seed;

import com.example.dms.user.Permission;
import com.example.dms.user.PermissionNames;
import com.example.dms.user.PermissionRepository;
import com.example.dms.user.Role;
import com.example.dms.user.RoleRepository;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class SystemRoleProvisioner {

    public static final String OWNER = "OWNER";
    public static final String SALES = "SALE_STAFF";
    public static final String WAREHOUSE = "WAREHOUSE_STAFF";
    public static final String ACCOUNTANT = "ACCOUNTANT";

    private final PermissionRepository perms;
    private final RoleRepository roles;

    @Transactional
    public SystemRoles ensureSystemRoles() {
        Map<String, Permission> permissionMap = ensurePermissions();

        Role ownerRole = ensureRole(OWNER, permissionMap, PermissionNames.PRODUCT_VIEW,
            PermissionNames.PRODUCT_MANAGE, PermissionNames.CUSTOMER_VIEW,
            PermissionNames.CUSTOMER_MANAGE, PermissionNames.CUSTOMER_DEACTIVATE,
            PermissionNames.SALES_ORDER_VIEW,
            PermissionNames.SALES_ORDER_CREATE, PermissionNames.SALES_ORDER_CONFIRM,
            PermissionNames.SALES_ORDER_CANCEL, PermissionNames.INVOICE_VIEW,
            PermissionNames.INVOICE_ISSUE,
            PermissionNames.INVENTORY_VIEW,
            PermissionNames.INVENTORY_MANAGE, PermissionNames.PAYMENT_CREATE,
            PermissionNames.DEBT_VIEW, PermissionNames.REPORT_VIEW, PermissionNames.AUDIT_VIEW,
            PermissionNames.NOTIFICATION_VIEW,
            PermissionNames.TEAM_MANAGE,
            PermissionNames.AI_HELP_VIEW);
        Role salesRole = ensureRole(SALES, permissionMap, PermissionNames.PRODUCT_VIEW,
            PermissionNames.CUSTOMER_VIEW, PermissionNames.CUSTOMER_MANAGE,
            PermissionNames.SALES_ORDER_VIEW, PermissionNames.SALES_ORDER_CREATE,
            PermissionNames.SALES_ORDER_CONFIRM, PermissionNames.SALES_ORDER_CANCEL,
            PermissionNames.INVOICE_VIEW, PermissionNames.INVENTORY_VIEW,
            PermissionNames.NOTIFICATION_VIEW, PermissionNames.AI_HELP_VIEW);
        // Keep the optional warehouse system role for non-demo deployments and backward compatibility.
        ensureRole(WAREHOUSE, permissionMap, PermissionNames.PRODUCT_VIEW,
            PermissionNames.SALES_ORDER_VIEW, PermissionNames.SALES_ORDER_CONFIRM,
            PermissionNames.SALES_ORDER_CANCEL, PermissionNames.INVENTORY_VIEW,
            PermissionNames.INVENTORY_MANAGE, PermissionNames.NOTIFICATION_VIEW,
            PermissionNames.AI_HELP_VIEW);
        Role accountantRole = ensureRole(ACCOUNTANT, permissionMap, PermissionNames.PRODUCT_VIEW,
            PermissionNames.CUSTOMER_VIEW, PermissionNames.SALES_ORDER_VIEW,
            PermissionNames.INVOICE_VIEW, PermissionNames.INVOICE_ISSUE,
            PermissionNames.INVENTORY_VIEW, PermissionNames.INVENTORY_MANAGE,
            PermissionNames.PAYMENT_CREATE, PermissionNames.DEBT_VIEW,
            PermissionNames.REPORT_VIEW, PermissionNames.NOTIFICATION_VIEW,
            PermissionNames.AI_HELP_VIEW);

        return new SystemRoles(ownerRole, salesRole, accountantRole);
    }

    private Map<String, Permission> ensurePermissions() {
        Set<String> names = Set.of(
            PermissionNames.PRODUCT_VIEW,
            PermissionNames.PRODUCT_MANAGE,
            PermissionNames.CUSTOMER_VIEW,
            PermissionNames.CUSTOMER_MANAGE,
            PermissionNames.CUSTOMER_DEACTIVATE,
            PermissionNames.SALES_ORDER_VIEW,
            PermissionNames.SALES_ORDER_CREATE,
            PermissionNames.SALES_ORDER_CONFIRM,
            PermissionNames.SALES_ORDER_CANCEL,
            PermissionNames.INVOICE_VIEW,
            PermissionNames.INVOICE_ISSUE,
            PermissionNames.INVENTORY_VIEW,
            PermissionNames.INVENTORY_MANAGE,
            PermissionNames.PAYMENT_CREATE,
            PermissionNames.DEBT_VIEW,
            PermissionNames.REPORT_VIEW,
            PermissionNames.AUDIT_VIEW,
            PermissionNames.NOTIFICATION_VIEW,
            PermissionNames.TEAM_MANAGE,
            PermissionNames.AI_HELP_VIEW
        );

        names.forEach(name -> perms.findByName(name)
            .orElseGet(() -> perms.save(Permission.builder().name(name).build())));

        return perms.findAll()
            .stream()
            .collect(Collectors.toMap(Permission::getName, Function.identity()));
    }

    private Role ensureRole(
        String roleName,
        Map<String, Permission> permissionMap,
        String... permissionNames
    ) {
        Role role = roles.findByName(roleName)
            .orElseGet(() -> roles.save(Role.builder().name(roleName).tenantId(null).systemRole(true).build()));
        role.setTenantId(null);
        role.setSystemRole(true);
        role.setPermissions(Arrays.stream(permissionNames)
            .map(permissionMap::get)
            .collect(Collectors.toSet()));
        return roles.save(role);
    }

    public record SystemRoles(Role ownerRole, Role salesRole, Role accountantRole) {
    }
}
