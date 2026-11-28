package com.zimesfield.people.tenancy.application;

import com.zimesfield.people.identity.api.AuthenticatedIdentity;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Resolves only permission rows currently approved in People storage. */
@Service
public class TenantPermissionResolver {

    private static final String CURRENT_PERMISSIONS = """
            SELECT DISTINCT pc.permission_code
            FROM permission_catalog pc
            WHERE pc.active = true
              AND EXISTS (
                  SELECT 1
                  FROM user_identity ui
                  JOIN tenant_membership tm ON tm.identity_id = ui.identity_id
                  JOIN tenant t ON t.tenant_id = tm.tenant_id
                  WHERE ui.issuer = :issuer
                    AND ui.subject = :subject
                    AND tm.tenant_id = :tenantId
                    AND tm.status = 'ACTIVE'
                    AND t.status = 'ACTIVE'
                    AND (
                        EXISTS (
                            SELECT 1
                            FROM membership_role mr
                            JOIN role_permission rp ON rp.role = mr.role
                            WHERE mr.membership_id = tm.membership_id
                              AND mr.tenant_id = tm.tenant_id
                              AND rp.permission_code = pc.permission_code
                        )
                        OR EXISTS (
                            SELECT 1
                            FROM membership_permission_grant mpg
                            WHERE mpg.membership_id = tm.membership_id
                              AND mpg.tenant_id = tm.tenant_id
                              AND mpg.permission_code = pc.permission_code
                              AND mpg.scope_kind = 'TENANT'
                              AND mpg.scope_id = tm.tenant_id
                              AND mpg.granted_at <= statement_timestamp()
                              AND mpg.valid_until > statement_timestamp()
                        )
                    )
              )
            ORDER BY pc.permission_code
            """;

    private final DatabaseClient databaseClient;

    public TenantPermissionResolver(DatabaseClient databaseClient) {
        this.databaseClient = databaseClient;
    }

    public Flux<String> currentPermissions(AuthenticatedIdentity identity, String tenantId) {
        return databaseClient.sql(CURRENT_PERMISSIONS)
                .bind("issuer", identity.issuer())
                .bind("subject", identity.subject())
                .bind("tenantId", tenantId)
                .map((row, metadata) -> row.get("permission_code", String.class))
                .all();
    }

    public Mono<Boolean> hasPermission(AuthenticatedIdentity identity, String tenantId, String permissionCode) {
        return currentPermissions(identity, tenantId).any(permissionCode::equals);
    }

    public Mono<Void> requirePermission(AuthenticatedIdentity identity, String tenantId, String permissionCode) {
        return hasPermission(identity, tenantId, permissionCode)
                .filter(Boolean::booleanValue)
                .switchIfEmpty(Mono.error(new ForbiddenPermissionException(permissionCode)))
                .then();
    }
}
