package com.zimesfield.people.employment.adapter.in.web;

import com.zimesfield.people.employment.domain.Employment;
import com.zimesfield.people.employment.domain.EmploymentStatus;

import java.time.LocalDate;

public record EmploymentResponse(String id, String tenantId, String personId, String organisationId,
                                LocalDate startDate, LocalDate endDate, EmploymentStatus status) {
    public static EmploymentResponse from(Employment employment) {
        return new EmploymentResponse(employment.id().value(), employment.tenantId().value(),
                employment.personId().value(), employment.organisationId().value(), employment.startDate(),
                employment.endDate(), employment.status());
    }
}
