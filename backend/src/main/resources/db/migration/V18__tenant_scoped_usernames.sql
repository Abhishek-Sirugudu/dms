ALTER TABLE tenants
    ADD COLUMN tenant_code VARCHAR(64);

UPDATE tenants
SET tenant_code = CASE
    WHEN id = (SELECT MIN(id) FROM tenants) AND LOWER(TRIM(name)) = 'demo distributor' THEN 'demo'
    ELSE 'tenant-' || id
END
WHERE tenant_code IS NULL;

ALTER TABLE tenants
    ALTER COLUMN tenant_code SET NOT NULL;

CREATE UNIQUE INDEX ux_tenants_tenant_code ON tenants (LOWER(tenant_code));

ALTER TABLE app_users
    DROP CONSTRAINT IF EXISTS app_users_username_key;

DROP INDEX IF EXISTS app_users_username_key;

CREATE UNIQUE INDEX ux_app_users_tenant_username ON app_users (tenant_id, LOWER(username));
