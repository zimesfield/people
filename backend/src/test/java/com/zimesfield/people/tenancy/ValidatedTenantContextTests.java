package com.zimesfield.people.tenancy;

import com.zimesfield.people.identity.api.AuthenticatedIdentity;
import com.zimesfield.people.tenancy.api.ValidatedTenantContext;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ValidatedTenantContextTests {

    @Test
    void exposesValidatedIdentityAsAuditActorFacts() {
        var context = new ValidatedTenantContext(
                new AuthenticatedIdentity("https://issuer.example", "subject-123"),
                "tenant-123", Set.of(), Set.of());

        assertThat(context.actorIssuer()).isEqualTo("https://issuer.example");
        assertThat(context.actorSubject()).isEqualTo("subject-123");
    }
}
