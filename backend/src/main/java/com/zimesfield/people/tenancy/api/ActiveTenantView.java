package com.zimesfield.people.tenancy.api;

import java.util.List;

public record ActiveTenantView(String tenantId, String tenantName, List<String> roles, List<String> permissions) {
    public ActiveTenantView {
        roles = List.copyOf(roles);
        permissions = List.copyOf(permissions);
    }
}
