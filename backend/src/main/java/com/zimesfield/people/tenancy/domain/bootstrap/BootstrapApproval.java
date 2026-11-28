package com.zimesfield.people.tenancy.domain.bootstrap;

import com.zimesfield.people.identity.api.AuthenticatedIdentity;

import java.util.Objects;

/** Two distinct authorized operators approve the exact issuer/subject that may claim the first owner role. */
public record BootstrapApproval(
        AuthenticatedIdentity requestedBy,
        AuthenticatedIdentity approvedBy,
        AuthenticatedIdentity intendedOwner,
        String requestReference) {

    public BootstrapApproval {
        Objects.requireNonNull(requestedBy, "requestedBy");
        Objects.requireNonNull(approvedBy, "approvedBy");
        Objects.requireNonNull(intendedOwner, "intendedOwner");
        Objects.requireNonNull(requestReference, "requestReference");
        if (requestedBy.equals(approvedBy)) {
            throw new IllegalArgumentException("Bootstrap request and approval require distinct identities");
        }
        if (requestReference.isBlank()) {
            throw new IllegalArgumentException("Bootstrap request reference is required");
        }
    }
}
