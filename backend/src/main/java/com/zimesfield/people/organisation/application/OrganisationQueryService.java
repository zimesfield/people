package com.zimesfield.people.organisation.application;

import com.zimesfield.people.organisation.domain.Organisation;
import com.zimesfield.people.shared.identifier.Ulid;
import com.zimesfield.people.tenancy.api.ValidatedTenantContext;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;

@Service
public class OrganisationQueryService {

    private static final String ORGANISATION_READ = "ORGANISATION_READ";
    private final OrganisationReadPort organisations;

    public OrganisationQueryService(OrganisationReadPort organisations) {
        this.organisations = organisations;
    }

    public Flux<Organisation> activeOrganisations(ValidatedTenantContext tenantContext) {
        if (!tenantContext.hasPermission(ORGANISATION_READ)) {
            return Flux.error(new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "The required permission is not assigned: " + ORGANISATION_READ));
        }
        return organisations.findActiveByTenant(new Ulid(tenantContext.tenantId()));
    }
}
