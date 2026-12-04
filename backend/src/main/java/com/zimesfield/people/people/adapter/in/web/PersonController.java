package com.zimesfield.people.people.adapter.in.web;

import com.zimesfield.people.people.application.PersonService;
import com.zimesfield.people.tenancy.api.ValidatedTenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;


@RestController
@RequestMapping("/api/v1/tenants/people")
public class PersonController {
    private final PersonService service;

    public PersonController(PersonService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a tenant-local person", security = @SecurityRequirement(name = "bearerAuth"),
            parameters = @Parameter(name = "X-Tenant-ID", in = ParameterIn.HEADER, required = true,
                    schema = @Schema(type = "string", pattern = "^[0-7][0-9A-HJKMNP-TV-Z]{25}$")))
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Person created", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = PersonResponse.class))),
            @ApiResponse(responseCode = "400", description = "Invalid request", content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = org.springframework.http.ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Authentication or tenant context is missing"),
            @ApiResponse(responseCode = "403", description = "Permission or tenant membership is missing")})
    public Mono<PersonResponse> create(@Valid @RequestBody CreatePersonRequest request, ServerWebExchange exchange) {
        return service.create(context(exchange), request.firstName(), request.lastName(),
                        request.workEmail(), request.workPhone())
                .map(PersonResponse::from);
    }

    @GetMapping
    @Operation(summary = "List basic person records in the selected tenant", security = @SecurityRequirement(name = "bearerAuth"),
            parameters = {
                    @Parameter(name = "X-Tenant-ID", in = ParameterIn.HEADER, required = true),
                    @Parameter(name = "page", description = "Zero-based result page", schema = @Schema(minimum = "0")),
                    @Parameter(name = "size", description = "Page size from 1 to 100", schema = @Schema(minimum = "1", maximum = "100"))})
    @ApiResponse(responseCode = "200", description = "Tenant-scoped person page")
    public Flux<PersonResponse> list(@org.springframework.web.bind.annotation.RequestParam(defaultValue = "0") int page,
                                     @org.springframework.web.bind.annotation.RequestParam(defaultValue = "50") int size,
                                     ServerWebExchange exchange) {
        return service.list(context(exchange), page, size).map(PersonResponse::from);
    }

    @GetMapping("/{personId}")
    @Operation(summary = "Read a basic person record", security = @SecurityRequirement(name = "bearerAuth"),
            parameters = @Parameter(name = "X-Tenant-ID", in = ParameterIn.HEADER, required = true))
    @ApiResponses({@ApiResponse(responseCode = "200", description = "Tenant-scoped basic person"),
            @ApiResponse(responseCode = "401", description = "Authentication or tenant context is missing"),
            @ApiResponse(responseCode = "403", description = "Permission or tenant membership is missing"),
            @ApiResponse(responseCode = "404", description = "Person not found in the selected tenant")})
    public Mono<PersonResponse> get(@PathVariable String personId, ServerWebExchange exchange) {
        return service.get(context(exchange), personId).map(PersonResponse::from);
    }

    private ValidatedTenantContext context(ServerWebExchange exchange) {
        Object context = exchange.getAttribute(ValidatedTenantContext.EXCHANGE_ATTRIBUTE);
        if (context instanceof ValidatedTenantContext validated) {
            return validated;
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "A validated tenant context is required");
    }
}
