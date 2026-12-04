package com.zimesfield.people.people.adapter.in.web;

import com.zimesfield.people.people.domain.Person;
import com.zimesfield.people.people.domain.PersonStatus;

public record PersonResponse(String id, String tenantId, String firstName, String lastName,
                             String workEmail, String workPhone, PersonStatus status) {
    public static PersonResponse from(Person person) {
        return new PersonResponse(person.id().value(), person.tenantId().value(), person.firstName(), person.lastName(),
                person.workEmail(), person.workPhone(), person.status());
    }
}
