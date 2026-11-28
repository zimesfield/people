package com.zimesfield.people.shared.adapter.in.web;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;

class ApiExceptionHandlerTests {

    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    @Test
    void notFoundUsesRfc9457ProblemDetailsWithStableTitle() {
        var response = handler.status(new ResponseStatusException(HttpStatus.NOT_FOUND, "Resource not found"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody().getType().toString()).isEqualTo("about:blank");
        assertThat(response.getBody().getTitle()).isEqualTo("Not Found");
        assertThat(response.getBody().getDetail()).isEqualTo("Resource not found");
    }

    @Test
    void unexpectedErrorsReturnGenericProblemDetailsWithoutInternalMessages() {
        var response = handler.unexpected(new IllegalStateException("database password leaked"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody().getType().toString()).isEqualTo("about:blank");
        assertThat(response.getBody().getTitle()).isEqualTo("Internal Server Error");
        assertThat(response.getBody().getDetail()).isEqualTo("An unexpected error occurred");
        assertThat(response.getBody().getDetail()).doesNotContain("database password");
    }
}
