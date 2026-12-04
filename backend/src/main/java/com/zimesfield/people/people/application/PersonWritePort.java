package com.zimesfield.people.people.application;

import com.zimesfield.people.people.domain.Person;
import reactor.core.publisher.Mono;

public interface PersonWritePort {
    Mono<Person> create(Person person, String actorIssuer, String actorSubject, String requestId);
}
