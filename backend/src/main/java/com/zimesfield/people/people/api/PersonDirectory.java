package com.zimesfield.people.people.api;

import reactor.core.publisher.Mono;

public interface PersonDirectory {
    Mono<Boolean> existsActive(String tenantId, String personId);
}
