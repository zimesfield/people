package com.zimesfield.people.people.domain;

import com.zimesfield.people.shared.identifier.Ulid;

import java.util.Objects;

public record Person(
        Ulid id,
        Ulid tenantId,
        String firstName,
        String lastName,
        String workEmail,
        String workPhone,
        PersonStatus status) {

    public Person {
        Objects.requireNonNull(id);
        Objects.requireNonNull(tenantId);
        Objects.requireNonNull(firstName);
        Objects.requireNonNull(lastName);
        Objects.requireNonNull(status);
        if (firstName.isBlank() || firstName.length() > 100) {
            throw new IllegalArgumentException("firstName must contain 1 to 100 characters");
        }
        if (lastName.isBlank() || lastName.length() > 100) {
            throw new IllegalArgumentException("lastName must contain 1 to 100 characters");
        }
        if (workEmail != null && workEmail.length() > 254) {
            throw new IllegalArgumentException("workEmail cannot exceed 254 characters");
        }
        if (workPhone != null && !workPhone.matches("^\\+[0-9]{8,15}$")) {
            throw new IllegalArgumentException("workPhone must be an international E.164-style number");
        }
    }
}
