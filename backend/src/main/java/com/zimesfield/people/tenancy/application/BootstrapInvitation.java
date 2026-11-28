package com.zimesfield.people.tenancy.application;

import java.time.Instant;

/** The secret is returned once to the controlled operator; only its digest is persisted. */
public record BootstrapInvitation(String tenantId, String invitationId, String oneTimeToken, Instant expiresAt) {
}
