package com.zimesfield.people.employment.application;

import com.zimesfield.people.organisation.api.OrganisationDirectory;
import com.zimesfield.people.people.api.PersonDirectory;
import com.zimesfield.people.employment.application.EmploymentWritePort;
import com.zimesfield.people.shared.identifier.UlidGenerator;
import com.zimesfield.people.tenancy.api.ValidatedTenantContext;
import com.zimesfield.people.identity.api.AuthenticatedIdentity;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EmploymentServiceDateValidationTests {

    private static final String TENANT_ID = "01ARZ3NDEKTSV4RRFFQ69G5FAV";
    private static final String PERSON_ID = "01ARZ3NDEKTSV4RRFFQ69G5FAX";
    private static final String ORGANISATION_ID = "01ARZ3NDEKTSV4RRFFQ69G5FAY";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Africa/Lagos");

    @Test
    void dateImmediatelyBeforeLagosMidnightAcceptsTodayAndRejectsTomorrow() {
        Clock clock = Clock.fixed(Instant.parse("2026-01-01T22:59:59.999999999Z"), ZoneOffset.UTC);
        assertThat(clock.instant().atZone(BUSINESS_ZONE).toLocalDateTime())
                .isEqualTo(LocalDateTime.parse("2026-01-01T23:59:59.999999999"));
        LocalDate lagosToday = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        EmploymentService service = service(clock);

        assertAcceptedByDateGate(service, lagosToday);
        assertRejectedAsFuture(service, lagosToday.plusDays(1));
    }

    @Test
    void dateImmediatelyAfterLagosMidnightAcceptsNewTodayAndRejectsTomorrow() {
        Clock clock = Clock.fixed(Instant.parse("2026-01-01T23:00:00.000000001Z"), ZoneOffset.UTC);
        assertThat(clock.instant().atZone(BUSINESS_ZONE).toLocalDateTime())
                .isEqualTo(LocalDateTime.parse("2026-01-02T00:00:00.000000001"));
        LocalDate lagosToday = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        EmploymentService service = service(clock);

        assertAcceptedByDateGate(service, lagosToday);
        assertRejectedAsFuture(service, lagosToday.plusDays(1));
    }

    @SuppressWarnings("unchecked")
    private EmploymentService service(Clock clock) {
        PersonDirectory people = mock(PersonDirectory.class);
        OrganisationDirectory organisations = mock(OrganisationDirectory.class);
        EmploymentWritePort writes = mock(EmploymentWritePort.class);
        when(people.existsActive(TENANT_ID, PERSON_ID)).thenReturn(Mono.just(true));
        when(organisations.existsActive(TENANT_ID, ORGANISATION_ID)).thenReturn(Mono.just(true));
        when(writes.hasActive(TENANT_ID, PERSON_ID)).thenReturn(Mono.just(true));
        return new EmploymentService(
                new UlidGenerator(),
                mock(EmploymentReadPort.class),
                writes,
                people,
                organisations,
                clock);
    }

    private void assertAcceptedByDateGate(EmploymentService service, LocalDate startDate) {
        StepVerifier.create(service.create(context(), PERSON_ID, ORGANISATION_ID, startDate))
                .expectErrorSatisfies(error -> {
                    assertThat(error).isInstanceOf(ResponseStatusException.class);
                    assertThat(((ResponseStatusException) error).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                })
                .verify();
    }

    private void assertRejectedAsFuture(EmploymentService service, LocalDate startDate) {
        StepVerifier.create(service.create(context(), PERSON_ID, ORGANISATION_ID, startDate))
                .expectErrorSatisfies(error -> {
                    assertThat(error).isInstanceOf(ResponseStatusException.class);
                    assertThat(((ResponseStatusException) error).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                })
                .verify();
    }

    private ValidatedTenantContext context() {
        return new ValidatedTenantContext(new AuthenticatedIdentity("https://issuer.example", "subject-1"),
                TENANT_ID, Set.of(), Set.of("employment.manage"));
    }
}
