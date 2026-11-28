package com.zimesfield.people.organisation.domain;

import com.zimesfield.people.shared.identifier.Ulid;

import java.time.Instant;
import java.util.Objects;

/** Tenant-owned legal or operating entity; it is distinct from its customer tenant. */
public record Organisation(
        Ulid id,
        Ulid tenantId,
        String businessKey,
        String legalName,
        String displayName,
        OrganisationStatus status,
        Instant createdAt,
        Instant updatedAt,
        String createdBy,
        String updatedBy) {

    public Organisation {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        if (businessKey == null || businessKey.isBlank() || legalName == null || legalName.isBlank()) {
            throw new IllegalArgumentException("Organisation business key and legal name are required");
        }
    }
}
