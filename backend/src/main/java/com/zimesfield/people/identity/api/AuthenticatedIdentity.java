package com.zimesfield.people.identity.api;

import java.util.Objects;

/** Stable identity facts validated from an authentication token. */
public record AuthenticatedIdentity(String issuer, String subject) {
    public AuthenticatedIdentity {
        Objects.requireNonNull(issuer, "issuer");
        Objects.requireNonNull(subject, "subject");
        if (issuer.isBlank() || subject.isBlank()) {
            throw new IllegalArgumentException("Issuer and subject are required");
        }
    }
}
