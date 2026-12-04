package com.zimesfield.people.tenancy.adapter.in.web;

import com.zimesfield.people.identity.api.AuthenticatedIdentity;
import com.zimesfield.people.shared.identifier.Ulid;
import com.zimesfield.people.shared.identifier.UlidGenerator;
import com.zimesfield.people.tenancy.api.ValidatedTenantContext;
import com.zimesfield.people.tenancy.application.ForbiddenMembershipException;
import com.zimesfield.people.tenancy.application.TenantMembershipService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;

/** Validates the untrusted X-Tenant-ID selector against current People membership on every scoped request. */
@Component
@Order(-99)
public class TenantContextWebFilter implements WebFilter {

    public static final String TENANT_HEADER = "X-Tenant-ID";
    public static final String VALIDATED_CONTEXT_ATTRIBUTE = ValidatedTenantContext.EXCHANGE_ATTRIBUTE;
    private static final String TENANT_API_PREFIX = "/api/v1/tenants/";

    private final TenantMembershipService memberships;
    private final UlidGenerator ids;

    @Autowired
    public TenantContextWebFilter(TenantMembershipService memberships, UlidGenerator ids) {
        this.memberships = memberships;
        this.ids = ids;
    }

    public TenantContextWebFilter(TenantMembershipService memberships) {
        this(memberships, new UlidGenerator());
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String path = exchange.getRequest().getPath().value();
        if (!path.equals("/api/v1/tenants") && !path.startsWith(TENANT_API_PREFIX)) {
            return chain.filter(exchange);
        }

        var tenantHeaders = exchange.getRequest().getHeaders().get(TENANT_HEADER);
        if (tenantHeaders == null || tenantHeaders.size() != 1 || tenantHeaders.getFirst() == null) {
            return problem(exchange, HttpStatus.BAD_REQUEST, "Tenant selector required",
                    "Provide exactly one X-Tenant-ID header for this tenant-scoped request.");
        }

        String tenantId = tenantHeaders.getFirst();
        try {
            new Ulid(tenantId);
        } catch (IllegalArgumentException exception) {
            return problem(exchange, HttpStatus.BAD_REQUEST, "Invalid tenant selector",
                    "X-Tenant-ID must be a canonical ULID.");
        }

        return ReactiveSecurityContextHolder.getContext()
                .map(context -> context.getAuthentication())
                .filter(java.util.Objects::nonNull)
                .map(authentication -> authentication.getPrincipal())
                .filter(Jwt.class::isInstance)
                .cast(Jwt.class)
                .flatMap(jwt -> {
                    AuthenticatedIdentity identity = new AuthenticatedIdentity(
                            jwt.getIssuer().toString(), jwt.getSubject());
                    return memberships.selectActiveTenant(identity, tenantId)
                            .flatMap(active -> {
                                var validated = new ValidatedTenantContext(
                                        identity,
                                        active.tenantId(),
                                        java.util.Set.copyOf(active.roles()),
                                        java.util.Set.copyOf(active.permissions()),
                                        ids.next().value());
                                exchange.getResponse().getHeaders().set("X-Request-ID", validated.requestId());
                                exchange.getAttributes().put(VALIDATED_CONTEXT_ATTRIBUTE, validated);
                                return chain.filter(exchange)
                                        .contextWrite(context -> context.put(ValidatedTenantContext.class, validated))
                                        .thenReturn(Boolean.TRUE);
                            });
                })
                .switchIfEmpty(Mono.defer(() -> problem(exchange, HttpStatus.UNAUTHORIZED,
                                "Authentication required", "A validated user identity is required.")
                        .thenReturn(Boolean.FALSE)))
                .onErrorResume(ForbiddenMembershipException.class, ignored -> problem(exchange, HttpStatus.FORBIDDEN,
                                "Tenant access denied", "An active membership in the selected tenant is required.")
                        .thenReturn(Boolean.FALSE))
                .then();
    }

    private Mono<Void> problem(ServerWebExchange exchange, HttpStatus status, String title, String detail) {
        String body = "{\"type\":\"about:blank\",\"title\":\"" + title
                + "\",\"status\":" + status.value() + ",\"detail\":\"" + detail + "\"}";
        var response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.valueOf("application/problem+json"));
        return response.writeWith(Mono.just(response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8))));
    }
}
