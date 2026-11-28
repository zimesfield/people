package com.zimesfield.people.tenancy.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record TenantSelection(
        @NotNull
        @Pattern(regexp = "^[0-7][0-9A-HJKMNP-TV-Z]{25}$")
        String tenantId) {
}
