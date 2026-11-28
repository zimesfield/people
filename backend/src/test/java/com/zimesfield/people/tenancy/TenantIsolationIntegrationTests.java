package com.zimesfield.people.tenancy;

import com.zimesfield.people.identity.api.AuthenticatedIdentity;
import com.zimesfield.people.tenancy.application.ForbiddenMembershipException;
import com.zimesfield.people.tenancy.application.TenantPermissionResolver;
import com.zimesfield.people.tenancy.application.TenantMembershipService;
import com.zimesfield.people.tenancy.adapter.out.persistence.TenantTransactionExecutor;
import com.zimesfield.people.tenancy.application.MembershipRoleService;
import com.zimesfield.people.tenancy.application.ForbiddenPermissionException;
import com.zimesfield.people.tenancy.domain.authorization.TenantRole;
import com.zimesfield.people.organisation.application.OrganisationQueryService;
import com.zimesfield.people.tenancy.api.ValidatedTenantContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import reactor.test.StepVerifier;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Flux;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(TenantIsolationIntegrationTests.ProbeConfiguration.class)
class TenantIsolationIntegrationTests {

    private static final String TENANT_A = "01ARZ3NDEKTSV4RRFFQ69G5FAV";
    private static final String TENANT_B = "01ARZ3NDEKTSV4RRFFQ69G5FAW";
    private static final String IDENTITY_ID = "01ARZ3NDEKTSV4RRFFQ69G5FAX";
    private static final String APPROVER_IDENTITY_ID = "01ARZ3NDEKTSV4RRFFQ69G5FB1";
    private static final String MEMBERSHIP_A = "01ARZ3NDEKTSV4RRFFQ69G5FAY";
    private static final String MEMBERSHIP_B = "01ARZ3NDEKTSV4RRFFQ69G5FAZ";
    private static final String ISSUER = "https://keycloak.example/realms/zimesfield";
    private static final String SUBJECT = "integration-user";

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine")
            .withInitScript("postgres-init.sql");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        String jdbcUrl = POSTGRES.getJdbcUrl();
        String r2dbcUrl = jdbcUrl.replace("jdbc:", "r2dbc:");
        registry.add("spring.r2dbc.url", () -> r2dbcUrl);
        registry.add("spring.liquibase.enabled", () -> true);
        registry.add("spring.r2dbc.username", POSTGRES::getUsername);
        registry.add("spring.r2dbc.password", POSTGRES::getPassword);
        registry.add("spring.r2dbc.pool.initial-size", () -> 1);
        registry.add("spring.r2dbc.pool.max-size", () -> 1);
        registry.add("spring.liquibase.url", POSTGRES::getJdbcUrl);
        registry.add("spring.liquibase.user", POSTGRES::getUsername);
        registry.add("spring.liquibase.password", POSTGRES::getPassword);
    }

    @Autowired
    DatabaseClient databaseClient;

    @Autowired
    TenantMembershipService membershipService;

    @Autowired
    MembershipRoleService roleService;

    @Autowired
    OrganisationQueryService organisationQueryService;

    @Autowired
    TenantPermissionResolver permissionResolver;

    @Autowired
    TenantTransactionExecutor tenantTransactions;

    @Autowired
    ApplicationContext applicationContext;

    @BeforeEach
    void seedMemberships() {
        databaseClient.sql("DELETE FROM membership_permission_audit").fetch().rowsUpdated().block();
        databaseClient.sql("DELETE FROM membership_permission_grant").fetch().rowsUpdated().block();
        databaseClient.sql("DELETE FROM role_permission").fetch().rowsUpdated().block();
        databaseClient.sql("DELETE FROM permission_catalog").fetch().rowsUpdated().block();
        databaseClient.sql("DELETE FROM membership_role").fetch().rowsUpdated().block();
        databaseClient.sql("DELETE FROM tenant_membership").fetch().rowsUpdated().block();
        databaseClient.sql("DELETE FROM organisation").fetch().rowsUpdated().block();
        databaseClient.sql("DELETE FROM user_identity").fetch().rowsUpdated().block();
        databaseClient.sql("DELETE FROM tenant").fetch().rowsUpdated().block();

        insertTenant(TENANT_A, "Tenant A");
        insertTenant(TENANT_B, "Tenant B");
        databaseClient.sql("""
                        INSERT INTO user_identity (identity_id, issuer, subject)
                        VALUES (:id, :issuer, :subject)
                        """)
                .bind("id", IDENTITY_ID).bind("issuer", ISSUER).bind("subject", SUBJECT)
                .fetch().rowsUpdated().block();
        databaseClient.sql("""
                        INSERT INTO user_identity (identity_id, issuer, subject)
                        VALUES (:id, :issuer, 'integration-approver')
                        """)
                .bind("id", APPROVER_IDENTITY_ID).bind("issuer", ISSUER)
                .fetch().rowsUpdated().block();
        insertMembership(MEMBERSHIP_A, TENANT_A);
        insertMembership(MEMBERSHIP_B, TENANT_B);
        databaseClient.sql("""
                        INSERT INTO membership_role (membership_id, tenant_id, role)
                        VALUES (:membership, :tenant, 'HR_MANAGER')
                        """)
                .bind("membership", MEMBERSHIP_A).bind("tenant", TENANT_A)
                .fetch().rowsUpdated().block();
    }

    @Test
    void listsOnlyTenantsWithAnActiveMembershipForTheAuthenticatedIdentity() {
        var memberships = membershipService.activeTenants(new AuthenticatedIdentity(ISSUER, SUBJECT))
                .collectList().block();

        assertThat(memberships).hasSize(2);
        assertThat(memberships).extracting("tenantId").containsExactly(TENANT_A, TENANT_B);
        assertThat(memberships.getFirst().roles()).containsExactly("HR_MANAGER");
        assertThat(memberships).allSatisfy(membership -> assertThat(membership.permissions()).isEmpty());
    }

    @Test
    void sensitivePermissionIsNotInferredFromAnAdministrativeRoleName() {
        databaseClient.sql("""
                        INSERT INTO permission_catalog (permission_code, description, risk_class, scope_kind)
                        VALUES ('EMPLOYEE_RECORD_READ_SENSITIVE', 'Sensitive employee record access', 'SENSITIVE', 'TENANT')
                        """)
                .fetch().rowsUpdated().block();
        databaseClient.sql("""
                        INSERT INTO membership_role (membership_id, tenant_id, role)
                        VALUES (:membership, :tenant, 'TENANT_OWNER')
                        """)
                .bind("membership", MEMBERSHIP_A).bind("tenant", TENANT_A)
                .fetch().rowsUpdated().block();

        StepVerifier.create(permissionResolver.currentPermissions(
                        new AuthenticatedIdentity(ISSUER, SUBJECT), TENANT_A))
                .verifyComplete();
    }

    @Test
    void organisationScopedExceptionalGrantDoesNotBecomeTenantWide() {
        databaseClient.sql("""
                        INSERT INTO permission_catalog (permission_code, description, risk_class, scope_kind)
                        VALUES ('EMPLOYEE_EXPORT', 'Employee export', 'EXPORT', 'ORGANISATION')
                        """)
                .fetch().rowsUpdated().block();
        databaseClient.sql("""
                        INSERT INTO membership_permission_grant
                            (grant_id, membership_id, tenant_id, permission_code, scope_kind, scope_id,
                             purpose_code, requested_by_identity_id, approved_by_identity_id, valid_until)
                        VALUES ('01ARZ3NDEKTSV4RRFFQ69G5FB0', :membership, :tenant, 'EMPLOYEE_EXPORT',
                                'ORGANISATION', '01ARZ3NDEKTSV4RRFFQ69G5FB2', 'TEST_ONLY',
                                :requester, :approver, statement_timestamp() + interval '1 hour')
                        """)
                .bind("membership", MEMBERSHIP_A).bind("tenant", TENANT_A)
                .bind("requester", IDENTITY_ID).bind("approver", APPROVER_IDENTITY_ID)
                .fetch().rowsUpdated().block();
        databaseClient.sql("""
                        INSERT INTO permission_catalog (permission_code, description, risk_class, scope_kind)
                        VALUES ('TENANT_DATA_READ', 'Tenant data read', 'SENSITIVE', 'TENANT')
                        """)
                .fetch().rowsUpdated().block();
        databaseClient.sql("""
                        INSERT INTO membership_permission_grant
                            (grant_id, membership_id, tenant_id, permission_code, scope_kind, scope_id,
                             purpose_code, requested_by_identity_id, approved_by_identity_id, valid_until)
                        VALUES ('01ARZ3NDEKTSV4RRFFQ69G5FB3', :membership, :tenant, 'TENANT_DATA_READ',
                                'TENANT', :tenant, 'TEST_ONLY', :requester, :approver,
                                statement_timestamp() + interval '1 hour')
                        """)
                .bind("membership", MEMBERSHIP_A).bind("tenant", TENANT_A)
                .bind("requester", IDENTITY_ID).bind("approver", APPROVER_IDENTITY_ID)
                .fetch().rowsUpdated().block();

        StepVerifier.create(permissionResolver.currentPermissions(
                        new AuthenticatedIdentity(ISSUER, SUBJECT), TENANT_A))
                .expectNext("TENANT_DATA_READ")
                .verifyComplete();
    }

    @Test
    void roleChangesAreDeniedUntilRoleAdministrationPermissionIsExplicitlyGranted() {
        StepVerifier.create(roleService.grant(
                        new AuthenticatedIdentity(ISSUER, SUBJECT),
                        null,
                        TENANT_A,
                        MEMBERSHIP_B,
                        TenantRole.HR_MANAGER,
                        "request-role-grant"))
                .expectError(ForbiddenPermissionException.class)
                .verify();

        StepVerifier.create(databaseClient.sql("SELECT count(*) FROM membership_role_audit")
                        .map((row, metadata) -> row.get(0, Long.class)).one())
                .expectNext(0L)
                .verifyComplete();
    }

    @Test
    void inactiveMembershipCannotSelectItsTenant() {
        databaseClient.sql("UPDATE tenant_membership SET status = 'REVOKED' WHERE membership_id = :id")
                .bind("id", MEMBERSHIP_B).fetch().rowsUpdated().block();

        StepVerifier.create(membershipService.selectActiveTenant(
                        new AuthenticatedIdentity(ISSUER, SUBJECT), TENANT_B))
                .expectError(ForbiddenMembershipException.class)
                .verify();
    }

    @Test
    void tenantRoleCannotBeAttachedToAnotherTenantsMembership() {
        StepVerifier.create(databaseClient.sql("""
                        INSERT INTO membership_role (membership_id, tenant_id, role)
                        VALUES (:membership, :tenant, 'TENANT_ADMIN')
                        """)
                .bind("membership", MEMBERSHIP_A).bind("tenant", TENANT_B)
                .fetch().rowsUpdated())
                .expectError()
                .verify();
    }

    @Test
    void organisationReadPortScopesRowsToValidatedTenantAndRequiresPermission() {
        databaseClient.sql("""
                        INSERT INTO organisation (organisation_id, tenant_id, business_key, legal_name)
                        VALUES ('01ARZ3NDEKTSV4RRFFQ69G5FC0', :tenant, 'A-ORG', 'Tenant A Organisation')
                        """)
                .bind("tenant", TENANT_A).fetch().rowsUpdated().block();
        databaseClient.sql("""
                        INSERT INTO organisation (organisation_id, tenant_id, business_key, legal_name)
                        VALUES ('01ARZ3NDEKTSV4RRFFQ69G5FC1', :tenant, 'B-ORG', 'Tenant B Organisation')
                        """)
                .bind("tenant", TENANT_B).fetch().rowsUpdated().block();

        var context = new ValidatedTenantContext(
                new AuthenticatedIdentity(ISSUER, SUBJECT), TENANT_A, java.util.Set.of(),
                java.util.Set.of("ORGANISATION_READ"));
        var organisations = organisationQueryService.activeOrganisations(context).collectList().block();

        assertThat(organisations).hasSize(1);
        assertThat(organisations.getFirst().tenantId().value()).isEqualTo(TENANT_A);
        StepVerifier.create(organisationQueryService.activeOrganisations(
                        new ValidatedTenantContext(context.identity(), TENANT_A, java.util.Set.of(), java.util.Set.of())))
                .expectError(org.springframework.web.server.ResponseStatusException.class)
                .verify();
    }

    @Test
    void transactionLocalTenantStateIsClearedBeforePooledConnectionReuse() {
        assertThat(currentTenantInTransaction(TENANT_A).block()).isEqualTo(TENANT_A);
        assertThat(currentTenantOutsideTransaction().block()).isNullOrEmpty();
        assertThat(currentTenantInTransaction(TENANT_B).block()).isEqualTo(TENANT_B);
        assertThat(currentTenantOutsideTransaction().block()).isNullOrEmpty();
    }

    @Test
    void rollbackAndConcurrentAlternatingTenantRequestsDoNotLeakContext() {
        tenantTransactions.execute(TENANT_A, () -> Mono.error(new IllegalStateException("rollback probe")))
                .onErrorResume(IllegalStateException.class, ignored -> Mono.empty())
                .block();
        assertThat(currentTenantOutsideTransaction().block()).isNullOrEmpty();

        Flux.range(0, 20)
                .flatMap(index -> {
                    String tenantId = index % 2 == 0 ? TENANT_A : TENANT_B;
                    return currentTenantInTransaction(tenantId)
                            .map(actual -> new TenantResult(tenantId, actual));
                }, 8)
                .collectList()
                .block()
                .forEach(result -> assertThat(result.actualTenant()).isEqualTo(result.expectedTenant()));
    }

    @Test
    void runtimeRoleCannotRewriteAuditHistoryAndRlsRemainsDisabled() {
        var probe = databaseClient.sql("""
                        SELECT has_table_privilege('people_app_runtime', 'membership_role_audit', 'UPDATE') AS can_update,
                               has_table_privilege('people_app_runtime', 'membership_role_audit', 'DELETE') AS can_delete,
                               (SELECT relrowsecurity FROM pg_class WHERE relname = 'tenant_membership') AS rls_enabled
                        """)
                .map((row, metadata) -> new DatabaseSecurityProbe(
                        row.get("can_update", Boolean.class),
                        row.get("can_delete", Boolean.class),
                        row.get("rls_enabled", Boolean.class)))
                .one().block();

        assertThat(probe.canUpdateAudit()).isFalse();
        assertThat(probe.canDeleteAudit()).isFalse();
        assertThat(probe.rlsEnabled()).isFalse();
    }

    @Test
    void databaseMaintainsUpdatedAtAndPreservesApplicationActorAttribution() {
        var before = databaseClient.sql("SELECT updated_at FROM tenant WHERE tenant_id = :tenant")
                .bind("tenant", TENANT_A)
                .map((row, metadata) -> row.get("updated_at", java.time.OffsetDateTime.class))
                .one().block();

        databaseClient.sql("UPDATE tenant SET name = :name, updated_by = :actor WHERE tenant_id = :tenant")
                .bind("name", "Tenant A revised")
                .bind("actor", IDENTITY_ID)
                .bind("tenant", TENANT_A)
                .fetch().rowsUpdated().block();

        var after = databaseClient.sql("SELECT updated_at, updated_by FROM tenant WHERE tenant_id = :tenant")
                .bind("tenant", TENANT_A)
                .map((row, metadata) -> new AuditTimestamp(
                        row.get("updated_at", java.time.OffsetDateTime.class),
                        row.get("updated_by", String.class)))
                .one().block();

        assertThat(after.updatedAt()).isAfter(before);
        assertThat(after.updatedBy()).isEqualTo(IDENTITY_ID);
    }

    @Test
    void springSecurityPipelineValidatesTenantHeaderBeforeTenantScopedHandler() {
        WebTestClient client = WebTestClient.bindToApplicationContext(applicationContext)
                .apply(SecurityMockServerConfigurers.springSecurity())
                .configureClient()
                .build()
                .mutateWith(SecurityMockServerConfigurers.mockJwt().jwt(jwt -> jwt
                        .issuer(ISSUER)
                        .subject(SUBJECT)));
        client.get().uri("/api/v1/tenants/probe")
                .header("X-Tenant-ID", TENANT_A)
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class).isEqualTo(TENANT_A);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ProbeConfiguration {
        @Bean
        TenantScopedProbeController tenantScopedProbeController() {
            return new TenantScopedProbeController();
        }
    }

    @RestController
    @RequestMapping("/api/v1/tenants")
    static class TenantScopedProbeController {
        @GetMapping("/probe")
        Mono<String> probe(ServerWebExchange exchange) {
            var context = exchange.getAttribute(
                    com.zimesfield.people.tenancy.adapter.in.web.TenantContextWebFilter.VALIDATED_CONTEXT_ATTRIBUTE);
            return Mono.just(((com.zimesfield.people.tenancy.api.ValidatedTenantContext) context).tenantId());
        }
    }

    @Test
    void liquibaseFoundationChangesetWasApplied() {
        StepVerifier.create(databaseClient.sql("SELECT count(*) FROM databasechangelog WHERE id = '001-create-people-foundation'")
                        .map((row, metadata) -> row.get(0, Long.class))
                        .one())
                .expectNext(1L)
                .verifyComplete();
    }

    private Mono<String> currentTenantInTransaction(String tenantId) {
        return tenantTransactions.execute(tenantId, this::readCurrentTenant);
    }

    private Mono<String> currentTenantOutsideTransaction() {
        return readCurrentTenant();
    }

    private Mono<String> readCurrentTenant() {
        return databaseClient.sql("SELECT current_setting('app.tenant_id', true) AS tenant_id")
                .map((row, metadata) -> row.get("tenant_id", String.class))
                .one();
    }

    private record TenantResult(String expectedTenant, String actualTenant) {
    }

    private record DatabaseSecurityProbe(boolean canUpdateAudit, boolean canDeleteAudit, boolean rlsEnabled) {
    }

    private record AuditTimestamp(java.time.OffsetDateTime updatedAt, String updatedBy) {
    }

    private void insertTenant(String tenantId, String name) {
        databaseClient.sql("INSERT INTO tenant (tenant_id, name) VALUES (:id, :name)")
                .bind("id", tenantId).bind("name", name).fetch().rowsUpdated().block();
    }

    private void insertMembership(String membershipId, String tenantId) {
        databaseClient.sql("""
                        INSERT INTO tenant_membership (membership_id, tenant_id, identity_id)
                        VALUES (:membership, :tenant, :identity)
                        """)
                .bind("membership", membershipId).bind("tenant", tenantId).bind("identity", IDENTITY_ID)
                .fetch().rowsUpdated().block();
    }
}
