package com.zimesfield.people.tenancy.application;

import com.zimesfield.people.identity.api.AuthenticatedIdentity;
import reactor.core.publisher.Mono;

/** Must validate the separately approved operator authority, second approver authority and step-up evidence. */
public interface BootstrapOperatorAuthorizer {
    Mono<Void> authorizeRequest(AuthenticatedIdentity requester, String requestReference);

    Mono<Void> authorizeApproval(AuthenticatedIdentity approver, String requestReference);
}
