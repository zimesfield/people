package com.zimesfield.people.tenancy.application;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class ForbiddenMembershipException extends ResponseStatusException {
    public ForbiddenMembershipException() {
        super(HttpStatus.FORBIDDEN, "An active membership in the selected tenant is required");
    }
}
