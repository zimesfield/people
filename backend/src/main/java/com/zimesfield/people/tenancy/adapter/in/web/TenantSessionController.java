package com.zimesfield.people.tenancy.adapter.in.web;

import com.zimesfield.people.identity.api.AuthenticatedIdentity;
import com.zimesfield.people.tenancy.api.ActiveTenantView;
import com.zimesfield.people.tenancy.api.TenantMembershipView;
import com.zimesfield.people.tenancy.api.TenantSelection;
import com.zimesfield.people.tenancy.application.TenantMembershipService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Tenant session")
@SecurityRequirement(name = "bearerAuth")
public class TenantSessionController {

    private final TenantMembershipService memberships;

    public TenantSessionController(TenantMembershipService memberships) {
        this.memberships = memberships;
    }

    @GetMapping("/me/tenants")
    @Operation(summary = "List the authenticated user's active tenant memberships")
    public Flux<TenantMembershipView> tenants(@AuthenticationPrincipal Jwt jwt) {
        return memberships.activeTenants(identity(jwt));
    }

    @PostMapping("/session/tenant")
    @Operation(summary = "Validate and select an active tenant for this client session")
    public Mono<ActiveTenantView> selectTenant(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody TenantSelection selection) {
        return memberships.selectActiveTenant(identity(jwt), selection.tenantId());
    }

    private AuthenticatedIdentity identity(Jwt jwt) {
        return new AuthenticatedIdentity(jwt.getIssuer().toString(), jwt.getSubject());
    }
}
