package com.zimesfield.people.tenancy.api;

import com.zimesfield.people.identity.api.AuthenticatedIdentity;
import com.zimesfield.people.shared.identifier.UlidGenerator;

import java.util.Set;

/** Tenant scope constructed only after People-database membership validation. */
public record ValidatedTenantContext(
        AuthenticatedIdentity identity,
        String tenantId,
        Set<String> roles,
        Set<String> permissions,
        String requestId) {
    public static final String EXCHANGE_ATTRIBUTE =
            "com.zimesfield.people.tenancy.validatedTenantContext";

    public ValidatedTenantContext {
        roles = Set.copyOf(roles);
        permissions = Set.copyOf(permissions);
        if (requestId == null || requestId.isBlank()) {
            throw new IllegalArgumentException("requestId is required");
        }
    }

    public ValidatedTenantContext(AuthenticatedIdentity identity, String tenantId, Set<String> roles,
                                  Set<String> permissions) {
        this(identity, tenantId, roles, permissions, new UlidGenerator().next().value());
    }

    public boolean hasPermission(String permissionCode) {
        return permissions.contains(permissionCode);
    }

    public String actorIssuer() {
        return identity.issuer();
    }

    public String actorSubject() {
        return identity.subject();
    }
}
