package com.zimesfield.people.employment.domain;

import com.zimesfield.people.shared.identifier.Ulid;

import java.time.LocalDate;
import java.util.Objects;

public record Employment(Ulid id, Ulid tenantId, Ulid personId, Ulid organisationId,
                         LocalDate startDate, LocalDate endDate, EmploymentStatus status) {
    public Employment {
        Objects.requireNonNull(id);
        Objects.requireNonNull(tenantId);
        Objects.requireNonNull(personId);
        Objects.requireNonNull(organisationId);
        Objects.requireNonNull(startDate);
        Objects.requireNonNull(status);
        if (endDate != null && endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("endDate cannot precede startDate");
        }
        if (status == EmploymentStatus.ACTIVE && endDate != null) {
            throw new IllegalArgumentException("An active employment cannot have an endDate");
        }
        if (status == EmploymentStatus.ENDED && endDate == null) {
            throw new IllegalArgumentException("An ended employment requires an endDate");
        }
    }
}
