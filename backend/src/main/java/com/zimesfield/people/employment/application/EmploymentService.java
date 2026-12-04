package com.zimesfield.people.employment.application;

import com.zimesfield.people.employment.domain.Employment;
import com.zimesfield.people.employment.domain.EmploymentStatus;
import com.zimesfield.people.organisation.api.OrganisationDirectory;
import com.zimesfield.people.people.api.PersonDirectory;
import com.zimesfield.people.shared.identifier.Ulid;
import com.zimesfield.people.shared.identifier.UlidGenerator;
import com.zimesfield.people.tenancy.api.ValidatedTenantContext;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

@Service
public class EmploymentService {

    private static final String READ_PERMISSION = "employee.read.basic";
    private static final String CREATE_PERMISSION = "employment.manage";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Africa/Lagos");

    private final UlidGenerator ids;
    private final EmploymentReadPort employments;
    private final EmploymentWritePort employmentWrites;
    private final PersonDirectory people;
    private final OrganisationDirectory organisations;
    private final Clock clock;

    public EmploymentService(UlidGenerator ids, EmploymentReadPort employments, EmploymentWritePort employmentWrites,
                             PersonDirectory people,
                             OrganisationDirectory organisations, Clock clock) {
        this.ids = ids;
        this.employments = employments;
        this.employmentWrites = employmentWrites;
        this.people = people;
        this.organisations = organisations;
        this.clock = clock;
    }

    public Mono<Employment> create(ValidatedTenantContext context, String personId, String organisationId,
                                   LocalDate startDate) {
        require(context, CREATE_PERMISSION);
        if (startDate == null) {
            return Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST, "startDate is required"));
        }
        if (startDate.isAfter(LocalDate.now(clock.withZone(BUSINESS_ZONE)))) {
            return Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST, "startDate cannot be in the future"));
        }
        return people.existsActive(context.tenantId(), personId)
                .filter(Boolean::booleanValue)
                .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Active person was not found in the selected tenant")))
                .then(organisations.existsActive(context.tenantId(), organisationId)
                        .filter(Boolean::booleanValue)
                        .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND,
                                "Active organisation was not found in the selected tenant"))))
                .then(employmentWrites.hasActive(context.tenantId(), personId)
                        .flatMap(exists -> exists
                                ? Mono.error(new ResponseStatusException(HttpStatus.CONFLICT,
                                        "Person already has an active employment in this tenant"))
                                : insert(context, personId, organisationId, startDate)))
                .onErrorMap(DuplicateKeyException.class, exception -> new ResponseStatusException(
                        HttpStatus.CONFLICT, "Person already has an active employment in this tenant"));
    }

    public Mono<Employment> get(ValidatedTenantContext context, String employmentId) {
        require(context, READ_PERMISSION);
        return employments.findById(context.tenantId(), employmentId)
                .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND)));
    }

    public Flux<Employment> list(ValidatedTenantContext context) {
        return list(context, 0, 50);
    }

    public Flux<Employment> list(ValidatedTenantContext context, int page, int size) {
        require(context, READ_PERMISSION);
        if (page < 0 || size < 1 || size > 100) {
            return Flux.error(new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "page must be non-negative and size must be between 1 and 100"));
        }
        long offset = (long) page * size;
        return employments.findAll(context.tenantId(), offset, size);
    }

    private Mono<Employment> insert(ValidatedTenantContext context, String personId, String organisationId,
                                   LocalDate startDate) {
        Ulid id = ids.next();
        Employment employment = new Employment(id, new Ulid(context.tenantId()), new Ulid(personId),
                new Ulid(organisationId), startDate, null, EmploymentStatus.ACTIVE);
        return employmentWrites.create(employment, context.actorIssuer(), context.actorSubject(), context.requestId());
    }

    private void require(ValidatedTenantContext context, String permission) {
        if (!context.hasPermission(permission)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "The required permission is not assigned: " + permission);
        }
    }
}
