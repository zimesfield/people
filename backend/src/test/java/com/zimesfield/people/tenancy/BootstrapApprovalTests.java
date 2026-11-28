package com.zimesfield.people.tenancy;

import com.zimesfield.people.identity.api.AuthenticatedIdentity;
import com.zimesfield.people.tenancy.domain.bootstrap.BootstrapApproval;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BootstrapApprovalTests {

    @Test
    void bootstrapApprovalBindsTwoDistinctOperatorsToOneExactOwnerIdentity() {
        var requester = new AuthenticatedIdentity("https://issuer.example", "operator-a");
        var approver = new AuthenticatedIdentity("https://issuer.example", "operator-b");
        var owner = new AuthenticatedIdentity("https://issuer.example", "owner-subject");

        var approval = new BootstrapApproval(requester, approver, owner, "OPS-REQ-123");

        org.assertj.core.api.Assertions.assertThat(approval.intendedOwner()).isEqualTo(owner);
    }

    @Test
    void bootstrapApprovalRejectsTheSameIdentityActingAsBothOperators() {
        var operator = new AuthenticatedIdentity("https://issuer.example", "operator-a");

        assertThatThrownBy(() -> new BootstrapApproval(
                operator, operator, new AuthenticatedIdentity("https://issuer.example", "owner"), "OPS-REQ-123"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
