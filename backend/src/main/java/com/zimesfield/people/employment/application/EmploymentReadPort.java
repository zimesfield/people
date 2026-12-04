package com.zimesfield.people.employment.application;

import com.zimesfield.people.employment.domain.Employment;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface EmploymentReadPort {
    Mono<Employment> findById(String tenantId, String employmentId);
    Flux<Employment> findAll(String tenantId, long offset, int limit);
}
