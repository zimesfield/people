package com.zimesfield.people.employment.application;

import com.zimesfield.people.employment.domain.Employment;
import reactor.core.publisher.Mono;

public interface EmploymentWritePort {
    Mono<Boolean> hasActive(String tenantId, String personId);

    Mono<Employment> create(Employment employment, String actorIssuer, String actorSubject, String requestId);
}
