package com.zimesfield.people.tenancy.api;

import java.util.List;

public record TenantMembershipView(String tenantId, String tenantName, List<String> roles, List<String> permissions) {
    public TenantMembershipView {
        roles = List.copyOf(roles);
        permissions = List.copyOf(permissions);
    }
}
