package com.zimesfield.people.tenancy.application;

public final class LastTenantOwnerException extends RuntimeException {
    public LastTenantOwnerException() {
        super("The final active tenant owner cannot be removed");
    }
}
