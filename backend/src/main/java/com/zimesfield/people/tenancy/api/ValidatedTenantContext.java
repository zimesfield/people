package com.zimesfield.people.tenancy.api;

import com.zimesfield.people.identity.api.AuthenticatedIdentity;

import java.util.Set;

/** Tenant scope constructed only after People-database membership validation. */
public record ValidatedTenantContext(
        AuthenticatedIdentity identity,
        String tenantId,
        Set<String> roles,
        Set<String> permissions) {
    public ValidatedTenantContext {
        roles = Set.copyOf(roles);
        permissions = Set.copyOf(permissions);
    }

    public boolean hasPermission(String permissionCode) {
        return permissions.contains(permissionCode);
    }
}
