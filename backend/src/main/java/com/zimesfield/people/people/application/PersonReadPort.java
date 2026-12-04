package com.zimesfield.people.people.application;

import com.zimesfield.people.people.domain.Person;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface PersonReadPort {
    Mono<Person> findById(String tenantId, String personId);
    Flux<Person> findAll(String tenantId, long offset, int limit);
}
