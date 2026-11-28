package com.zimesfield.people.tenancy.application;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class ForbiddenPermissionException extends ResponseStatusException {
    public ForbiddenPermissionException(String permissionCode) {
        super(HttpStatus.FORBIDDEN, "The required permission is not assigned: " + permissionCode);
    }
}
