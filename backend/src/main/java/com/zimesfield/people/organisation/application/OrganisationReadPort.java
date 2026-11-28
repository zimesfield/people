package com.zimesfield.people.organisation.application;

import com.zimesfield.people.organisation.domain.Organisation;
import com.zimesfield.people.shared.identifier.Ulid;
import reactor.core.publisher.Flux;

public interface OrganisationReadPort {
    Flux<Organisation> findActiveByTenant(Ulid tenantId);
}
