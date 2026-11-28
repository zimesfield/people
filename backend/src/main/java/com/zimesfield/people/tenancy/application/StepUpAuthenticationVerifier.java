package com.zimesfield.people.tenancy.application;

import com.zimesfield.people.identity.api.AuthenticatedIdentity;
import reactor.core.publisher.Mono;

/** Adapter port for validating reviewed, recent step-up evidence from the configured identity flow. */
public interface StepUpAuthenticationVerifier {
    Mono<Void> requireStepUp(AuthenticatedIdentity identity);
}
