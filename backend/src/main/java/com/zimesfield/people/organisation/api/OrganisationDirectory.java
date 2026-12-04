package com.zimesfield.people.organisation.api;

import reactor.core.publisher.Mono;

public interface OrganisationDirectory {
    Mono<Boolean> existsActive(String tenantId, String organisationId);
}
