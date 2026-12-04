package com.zimesfield.people.employment.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.LocalDate;

public record CreateEmploymentRequest(
        @NotNull @Pattern(regexp = "^[0-7][0-9A-HJKMNP-TV-Z]{25}$") String personId,
        @NotNull @Pattern(regexp = "^[0-7][0-9A-HJKMNP-TV-Z]{25}$") String organisationId,
        @NotNull LocalDate startDate) {
}
