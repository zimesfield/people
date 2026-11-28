package com.zimesfield.people.tenancy;

import com.zimesfield.people.identity.api.AuthenticatedIdentity;
import com.zimesfield.people.tenancy.adapter.in.web.TenantContextWebFilter;
import com.zimesfield.people.tenancy.api.ActiveTenantView;
import com.zimesfield.people.tenancy.api.ValidatedTenantContext;
import com.zimesfield.people.tenancy.application.ForbiddenMembershipException;
import com.zimesfield.people.tenancy.application.TenantMembershipService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TenantContextWebFilterTests {

    private static final String TENANT_ID = "01ARZ3NDEKTSV4RRFFQ69G5FAV";
    private static final String ISSUER = "https://keycloak.example/realms/zimesfield";
    private static final String SUBJECT = "filter-user";

    @Test
    void acceptsOnlyDatabaseValidatedTenantAndCarriesValidatedContext() {
        TenantMembershipService memberships = mock(TenantMembershipService.class);
        when(memberships.selectActiveTenant(any(AuthenticatedIdentity.class), eq(TENANT_ID)))
                .thenReturn(Mono.just(new ActiveTenantView(TENANT_ID, "Tenant", List.of("EMPLOYEE"), List.of())));
        TenantContextWebFilter filter = new TenantContextWebFilter(memberships);
        var exchange = exchange(TENANT_ID);
        AtomicReference<ValidatedTenantContext> received = new AtomicReference<>();

        filter.filter(exchange, next -> {
                    received.set(next.getAttribute(TenantContextWebFilter.VALIDATED_CONTEXT_ATTRIBUTE));
                    return Mono.empty();
                })
                .contextWrite(ReactiveSecurityContextHolder.withAuthentication(authentication()))
                .block();

        assertThat(received.get()).isNotNull();
        assertThat(received.get().tenantId()).isEqualTo(TENANT_ID);
        assertThat(received.get().identity()).isEqualTo(new AuthenticatedIdentity(ISSUER, SUBJECT));
        assertThat(received.get().roles()).containsExactly("EMPLOYEE");
    }

    @Test
    void inactiveMembershipIsForbiddenAndClientCannotSkipSelectorValidation() {
        TenantMembershipService memberships = mock(TenantMembershipService.class);
        when(memberships.selectActiveTenant(any(AuthenticatedIdentity.class), eq(TENANT_ID)))
                .thenReturn(Mono.error(new ForbiddenMembershipException()));
        TenantContextWebFilter filter = new TenantContextWebFilter(memberships);
        var exchange = exchange(TENANT_ID);

        filter.filter(exchange, next -> Mono.empty())
                .contextWrite(ReactiveSecurityContextHolder.withAuthentication(authentication()))
                .block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(exchange.getResponse().getHeaders().getContentType().toString())
                .isEqualTo("application/problem+json");
    }

    @Test
    void malformedOrMissingTenantSelectorIsRejectedAsBadRequest() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/tenants/employees").build());
        var filter = new TenantContextWebFilter(mock(TenantMembershipService.class));

        filter.filter(exchange, next -> Mono.empty()).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void tenantScopedRequestWithoutAuthenticatedIdentityIsUnauthorized() {
        TenantMembershipService memberships = mock(TenantMembershipService.class);
        TenantContextWebFilter filter = new TenantContextWebFilter(memberships);
        var exchange = exchange(TENANT_ID);

        filter.filter(exchange, next -> Mono.empty()).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(exchange.getResponse().getHeaders().getContentType().toString())
                .isEqualTo("application/problem+json");
    }

    private MockServerWebExchange exchange(String tenantId) {
        return MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/tenants/employees")
                .header(TenantContextWebFilter.TENANT_HEADER, tenantId)
                .build());
    }

    private JwtAuthenticationToken authentication() {
        var now = Instant.now();
        var jwt = org.springframework.security.oauth2.jwt.Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .issuer(ISSUER)
                .subject(SUBJECT)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(60))
                .build();
        return new JwtAuthenticationToken(jwt);
    }
}
