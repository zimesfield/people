package com.zimesfield.people.tenancy.application;

import com.zimesfield.people.identity.api.AuthenticatedIdentity;
import com.zimesfield.people.tenancy.api.ActiveTenantView;
import com.zimesfield.people.tenancy.api.TenantMembershipView;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Service
public class TenantMembershipService {

    private final DatabaseClient databaseClient;
    private final TenantPermissionResolver permissionResolver;

    public TenantMembershipService(DatabaseClient databaseClient, TenantPermissionResolver permissionResolver) {
        this.databaseClient = databaseClient;
        this.permissionResolver = permissionResolver;
    }

    public Flux<TenantMembershipView> activeTenants(AuthenticatedIdentity identity) {
        return databaseClient.sql("""
                        SELECT t.tenant_id, t.name, mr.role
                        FROM user_identity ui
                        JOIN tenant_membership tm ON tm.identity_id = ui.identity_id
                        JOIN tenant t ON t.tenant_id = tm.tenant_id
                        LEFT JOIN membership_role mr
                          ON mr.membership_id = tm.membership_id AND mr.tenant_id = tm.tenant_id
                        WHERE ui.issuer = :issuer
                          AND ui.subject = :subject
                          AND tm.status = 'ACTIVE'
                          AND t.status = 'ACTIVE'
                        ORDER BY t.name, mr.role
                        """)
                .bind("issuer", identity.issuer())
                .bind("subject", identity.subject())
                .map((row, metadata) -> new MembershipRoleRow(
                        row.get("tenant_id", String.class),
                        row.get("name", String.class),
                        row.get("role", String.class)))
                .all()
                .bufferUntilChanged(MembershipRoleRow::tenantId)
                .concatMap(rows -> {
                    MembershipRoleRow first = rows.getFirst();
                    List<String> roles = rows.stream()
                            .map(MembershipRoleRow::role)
                            .filter(role -> role != null)
                            .toList();
                    return permissionResolver.currentPermissions(identity, first.tenantId())
                            .collectList()
                            .map(permissions -> new TenantMembershipView(
                                    first.tenantId(), first.tenantName(), roles, permissions));
                });
    }

    public Mono<ActiveTenantView> selectActiveTenant(AuthenticatedIdentity identity, String tenantId) {
        return databaseClient.sql("""
                        SELECT t.tenant_id, t.name, mr.role
                        FROM user_identity ui
                        JOIN tenant_membership tm ON tm.identity_id = ui.identity_id
                        JOIN tenant t ON t.tenant_id = tm.tenant_id
                        LEFT JOIN membership_role mr
                          ON mr.membership_id = tm.membership_id AND mr.tenant_id = tm.tenant_id
                        WHERE ui.issuer = :issuer
                          AND ui.subject = :subject
                          AND t.tenant_id = :tenantId
                          AND tm.status = 'ACTIVE'
                          AND t.status = 'ACTIVE'
                        ORDER BY mr.role
                        """)
                .bind("issuer", identity.issuer())
                .bind("subject", identity.subject())
                .bind("tenantId", tenantId)
                .map((row, metadata) -> new MembershipRoleRow(
                        row.get("tenant_id", String.class),
                        row.get("name", String.class),
                        row.get("role", String.class)))
                .all()
                .collectList()
                .filter(rows -> !rows.isEmpty())
                .switchIfEmpty(Mono.error(new ForbiddenMembershipException()))
                .flatMap(rows -> permissionResolver.currentPermissions(identity, rows.getFirst().tenantId())
                        .collectList()
                        .map(permissions -> new ActiveTenantView(
                                rows.getFirst().tenantId(),
                                rows.getFirst().tenantName(),
                                rows.stream().map(MembershipRoleRow::role).filter(role -> role != null).toList(),
                                permissions)));
    }

    private record MembershipRoleRow(String tenantId, String tenantName, String role) {
    }
}
