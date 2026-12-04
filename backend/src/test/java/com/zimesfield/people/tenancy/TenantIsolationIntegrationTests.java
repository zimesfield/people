package com.zimesfield.people.tenancy;

import com.zimesfield.people.identity.api.AuthenticatedIdentity;
import com.zimesfield.people.tenancy.application.ForbiddenMembershipException;
import com.zimesfield.people.tenancy.application.TenantPermissionResolver;
import com.zimesfield.people.tenancy.application.TenantMembershipService;
import com.zimesfield.people.tenancy.adapter.out.persistence.TenantTransactionExecutor;
import com.zimesfield.people.tenancy.application.MembershipRoleService;
import com.zimesfield.people.tenancy.application.ForbiddenPermissionException;
import com.zimesfield.people.tenancy.application.StepUpAuthenticationVerifier;
import com.zimesfield.people.tenancy.application.LastTenantOwnerException;
import com.zimesfield.people.tenancy.application.BootstrapOwnerService;
import com.zimesfield.people.tenancy.application.BootstrapOperatorAuthorizer;
import com.zimesfield.people.tenancy.application.BootstrapInvitation;
import com.zimesfield.people.tenancy.domain.bootstrap.BootstrapApproval;
import com.zimesfield.people.tenancy.domain.authorization.TenantRole;
import com.zimesfield.people.organisation.application.OrganisationQueryService;
import com.zimesfield.people.people.application.PersonService;
import com.zimesfield.people.employment.application.EmploymentService;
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
import io.r2dbc.spi.ConnectionFactories;
import io.r2dbc.spi.ConnectionFactoryOptions;
import io.r2dbc.spi.R2dbcException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.postgresql.ds.PGSimpleDataSource;
import liquibase.integration.spring.SpringLiquibase;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import reactor.test.StepVerifier;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Flux;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@SpringBootTest
@Import({TenantIsolationIntegrationTests.ProbeConfiguration.class,
        TenantIsolationIntegrationTests.RoleAuthorizationTestConfiguration.class})
class TenantIsolationIntegrationTests {

    private static final String TENANT_A = "01ARZ3NDEKTSV4RRFFQ69G5FAV";
    private static final String TENANT_B = "01ARZ3NDEKTSV4RRFFQ69G5FAW";
    private static final String IDENTITY_ID = "01ARZ3NDEKTSV4RRFFQ69G5FAX";
    private static final String APPROVER_IDENTITY_ID = "01ARZ3NDEKTSV4RRFFQ69G5FB1";
    private static final String MEMBERSHIP_A = "01ARZ3NDEKTSV4RRFFQ69G5FAY";
    private static final String MEMBERSHIP_B = "01ARZ3NDEKTSV4RRFFQ69G5FAZ";
    private static final String IDENTITY_TARGET = "01ARZ3NDEKTSV4RRFFQ69G5FB4";
    private static final String MEMBERSHIP_TARGET = "01ARZ3NDEKTSV4RRFFQ69G5FB5";
    private static final String MEMBERSHIP_APPROVER_A = "01ARZ3NDEKTSV4RRFFQ69G5FB6";
    private static final String MEMBERSHIP_OWNER_A = "01ARZ3NDEKTSV4RRFFQ69G5FB7";
    private static final String MEMBERSHIP_OWNER_B = "01ARZ3NDEKTSV4RRFFQ69G5FB8";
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
    PersonService personService;

    @Autowired
    EmploymentService employmentService;

    @Autowired
    TenantPermissionResolver permissionResolver;

    @Autowired
    TenantTransactionExecutor tenantTransactions;

    @Autowired
    TransactionalOperator transactions;

    @Autowired
    ApplicationContext applicationContext;

    @BeforeEach
    void seedMemberships() {
        databaseClient.sql("DELETE FROM employment_audit").fetch().rowsUpdated().block();
        databaseClient.sql("DELETE FROM person_audit").fetch().rowsUpdated().block();
        databaseClient.sql("DELETE FROM employment").fetch().rowsUpdated().block();
        databaseClient.sql("DELETE FROM person").fetch().rowsUpdated().block();
        databaseClient.sql("DELETE FROM tenant_bootstrap_audit").fetch().rowsUpdated().block();
        databaseClient.sql("DELETE FROM tenant_owner_invitation").fetch().rowsUpdated().block();
        databaseClient.sql("DELETE FROM membership_permission_audit").fetch().rowsUpdated().block();
        databaseClient.sql("DELETE FROM membership_role_audit").fetch().rowsUpdated().block();
        databaseClient.sql("DELETE FROM membership_audit").fetch().rowsUpdated().block();
        databaseClient.sql("DELETE FROM membership_permission_grant").fetch().rowsUpdated().block();
        databaseClient.sql("DELETE FROM role_permission").fetch().rowsUpdated().block();
        databaseClient.sql("DELETE FROM permission_catalog").fetch().rowsUpdated().block();
        databaseClient.sql("""
                        INSERT INTO permission_catalog (permission_code, description, risk_class, scope_kind, role_assignable)
                        VALUES ('employee.read.basic', 'Basic employee data', 'STANDARD', 'TENANT', true),
                               ('employment.manage', 'Manage employments', 'STANDARD', 'TENANT', true),
                               ('person.create', 'Create people', 'STANDARD', 'TENANT', true)
                        """).fetch().rowsUpdated().block();
        databaseClient.sql("""
                        INSERT INTO role_permission (role, permission_code)
                        VALUES ('TENANT_OWNER', 'employee.read.basic'),
                               ('TENANT_ADMIN', 'employee.read.basic'),
                               ('HR_MANAGER', 'employee.read.basic'),
                               ('TENANT_OWNER', 'employment.manage'),
                               ('TENANT_ADMIN', 'employment.manage'),
                               ('HR_MANAGER', 'employment.manage'),
                               ('HR_MANAGER', 'person.create')
                        """).fetch().rowsUpdated().block();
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
        assertThat(memberships.getFirst().permissions())
                .containsExactly("employee.read.basic", "employment.manage", "person.create");
        assertThat(memberships.getLast().permissions()).isEmpty();

        assertThat(membershipService.activeTenants(
                        new AuthenticatedIdentity("https://other-issuer.example", SUBJECT))
                .collectList().block()).isEmpty();
    }

    @Test
    void externalIdentityMappingIsUniqueByIssuerAndSubjectRatherThanEmail() {
        StepVerifier.create(databaseClient.sql("""
                        INSERT INTO user_identity (identity_id, issuer, subject)
                        VALUES ('01ARZ3NDEKTSV4RRFFQ69G5FC2', :issuer, :subject)
                        """)
                .bind("issuer", ISSUER)
                .bind("subject", SUBJECT)
                .fetch().rowsUpdated())
                .expectError()
                .verify();

        var otherIssuer = new AuthenticatedIdentity("https://other-issuer.example", SUBJECT);
        assertThat(membershipService.activeTenants(otherIssuer).collectList().block()).isEmpty();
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
                .expectNext("employee.read.basic", "employment.manage", "person.create")
                .verifyComplete();
        assertThat(permissionResolver.currentPermissions(new AuthenticatedIdentity(ISSUER, SUBJECT), TENANT_A)
                .collectList().block()).doesNotContain("EMPLOYEE_RECORD_READ_SENSITIVE");
    }

    @Test
    void approvedPeoplePermissionsAreSeededAndNonAssignablePermissionsCannotBeMappedToRoles() {
        var initialCounts = databaseClient.sql("""
                        SELECT (SELECT count(*) FROM permission_catalog) AS catalog_count,
                               (SELECT count(*) FROM role_permission) AS role_count,
                               (SELECT count(*) FROM membership_permission_grant) AS grant_count
                        """)
                .map((row, metadata) -> new long[]{
                        row.get("catalog_count", Long.class),
                        row.get("role_count", Long.class),
                        row.get("grant_count", Long.class)})
                .one().block();
        assertThat(initialCounts).containsExactly(3L, 7L, 0L);

        databaseClient.sql("""
                        INSERT INTO permission_catalog (permission_code, description, risk_class, scope_kind)
                        VALUES ('UNAPPROVED_TEST_PERMISSION', 'Must not be role assignable', 'SENSITIVE', 'TENANT')
                        """)
                .fetch().rowsUpdated().block();

        StepVerifier.create(databaseClient.sql("""
                        INSERT INTO role_permission (role, permission_code)
                        VALUES ('TENANT_OWNER', 'UNAPPROVED_TEST_PERMISSION')
                        """)
                .fetch().rowsUpdated())
                .expectError()
                .verify();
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
                .expectNext("TENANT_DATA_READ", "employee.read.basic", "employment.manage", "person.create")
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
    void roleProjectionAndAuditCommitTogetherAndSelfGrantOrAuditFailureRollBack() {
        databaseClient.sql("""
                        INSERT INTO user_identity (identity_id, issuer, subject)
                        VALUES (:id, :issuer, 'role-target')
                        """)
                .bind("id", IDENTITY_TARGET).bind("issuer", ISSUER)
                .fetch().rowsUpdated().block();
        databaseClient.sql("""
                        INSERT INTO tenant_membership (membership_id, tenant_id, identity_id)
                        VALUES (:membership, :tenant, :identity)
                        """)
                .bind("membership", MEMBERSHIP_TARGET).bind("tenant", TENANT_A).bind("identity", IDENTITY_TARGET)
                .fetch().rowsUpdated().block();
        databaseClient.sql("""
                        INSERT INTO permission_catalog
                            (permission_code, description, risk_class, scope_kind, role_assignable)
                        VALUES ('MEMBERSHIP_ROLE_ADMINISTRATION', 'Test-only role administration', 'STANDARD', 'TENANT', true)
                        """)
                .fetch().rowsUpdated().block();
        databaseClient.sql("""
                        INSERT INTO role_permission (role, permission_code)
                        VALUES ('TENANT_OWNER', 'MEMBERSHIP_ROLE_ADMINISTRATION')
                        """)
                .fetch().rowsUpdated().block();
        databaseClient.sql("""
                        INSERT INTO membership_role (membership_id, tenant_id, role)
                        VALUES (:membership, :tenant, 'TENANT_OWNER')
                        """)
                .bind("membership", MEMBERSHIP_A).bind("tenant", TENANT_A)
                .fetch().rowsUpdated().block();

        var actor = new AuthenticatedIdentity(ISSUER, SUBJECT);
        StepVerifier.create(roleService.grant(actor, null, TENANT_A, MEMBERSHIP_A,
                        TenantRole.HR_MANAGER, "self-grant-probe"))
                .expectError(ForbiddenMembershipException.class)
                .verify();
        StepVerifier.create(roleService.grant(actor, null, TENANT_A, MEMBERSHIP_TARGET,
                        TenantRole.HR_MANAGER, "role-grant-commit"))
                .verifyComplete();
        assertThat(roleAssignmentCount(MEMBERSHIP_TARGET, "HR_MANAGER")).isEqualTo(1L);
        assertThat(roleAuditCount("role-grant-commit")).isEqualTo(1L);

        StepVerifier.create(roleService.grant(actor, null, TENANT_A, MEMBERSHIP_TARGET,
                        TenantRole.TENANT_ADMIN, null))
                .expectError()
                .verify();
        assertThat(roleAssignmentCount(MEMBERSHIP_TARGET, "TENANT_ADMIN")).isZero();
        assertThat(roleAuditCount("role-grant-commit")).isEqualTo(1L);

        StepVerifier.create(roleService.revoke(actor, null, TENANT_A, MEMBERSHIP_TARGET,
                        TenantRole.HR_MANAGER, "role-revoke-commit"))
                .verifyComplete();
        assertThat(roleAssignmentCount(MEMBERSHIP_TARGET, "HR_MANAGER")).isZero();
        assertThat(roleAuditCount("role-revoke-commit")).isEqualTo(1L);
    }

    @Test
    void privilegedRoleChangesRequireIndependentApprovalAndNeverRemoveTheLastActiveOwner() {
        insertMembershipFor(APPROVER_IDENTITY_ID, MEMBERSHIP_APPROVER_A, TENANT_A);
        insertIdentityAndMembership("owner-a", MEMBERSHIP_OWNER_A);
        insertIdentityAndMembership("owner-b", MEMBERSHIP_OWNER_B);
        databaseClient.sql("""
                        INSERT INTO permission_catalog
                            (permission_code, description, risk_class, scope_kind, role_assignable)
                        VALUES ('MEMBERSHIP_ROLE_ADMINISTRATION', 'Test-only administration', 'STANDARD', 'TENANT', true),
                               ('MEMBERSHIP_ROLE_APPROVAL', 'Test-only approval', 'STANDARD', 'TENANT', true)
                        """)
                .fetch().rowsUpdated().block();
        databaseClient.sql("""
                        INSERT INTO role_permission (role, permission_code)
                        VALUES ('TENANT_ADMIN', 'MEMBERSHIP_ROLE_ADMINISTRATION'),
                               ('TENANT_ADMIN', 'MEMBERSHIP_ROLE_APPROVAL')
                        """)
                .fetch().rowsUpdated().block();
        databaseClient.sql("""
                        INSERT INTO membership_role (membership_id, tenant_id, role)
                        VALUES (:actorMembership, :tenant, 'TENANT_ADMIN'),
                               (:approverMembership, :tenant, 'TENANT_ADMIN'),
                               (:ownerA, :tenant, 'TENANT_OWNER'),
                               (:ownerB, :tenant, 'TENANT_OWNER')
                        """)
                .bind("actorMembership", MEMBERSHIP_A)
                .bind("approverMembership", MEMBERSHIP_APPROVER_A)
                .bind("ownerA", MEMBERSHIP_OWNER_A)
                .bind("ownerB", MEMBERSHIP_OWNER_B)
                .bind("tenant", TENANT_A)
                .fetch().rowsUpdated().block();

        var actor = new AuthenticatedIdentity(ISSUER, SUBJECT);
        var approver = new AuthenticatedIdentity(ISSUER, "integration-approver");
        StepVerifier.create(roleService.revoke(actor, null, TENANT_A, MEMBERSHIP_OWNER_A,
                        TenantRole.TENANT_OWNER, "missing-independent-approval"))
                .expectError(ForbiddenPermissionException.class)
                .verify();
        assertThat(roleAssignmentCount(MEMBERSHIP_OWNER_A, TenantRole.TENANT_OWNER.name())).isEqualTo(1L);

        StepVerifier.create(roleService.revoke(actor, approver, TENANT_A, MEMBERSHIP_OWNER_A,
                        TenantRole.TENANT_OWNER, "revoke-owner-a"))
                .verifyComplete();
        StepVerifier.create(roleService.revoke(actor, approver, TENANT_A, MEMBERSHIP_OWNER_B,
                        TenantRole.TENANT_OWNER, "revoke-last-owner"))
                .expectError(LastTenantOwnerException.class)
                .verify();
        assertThat(roleAssignmentCount(MEMBERSHIP_OWNER_B, TenantRole.TENANT_OWNER.name())).isEqualTo(1L);
    }

    @Test
    void bootstrapOwnerIsNotActivatedAsAnApplicationBean() {
        assertThat(applicationContext.getBeansOfType(BootstrapOwnerService.class)).isEmpty();
    }

    @Test
    void bootstrapInvitationRequiresExactSubjectAndRedeemsOnlyOnceEvenConcurrently() {
        BootstrapOwnerService bootstrap = bootstrapService();
        BootstrapApproval approval = bootstrapApproval("bootstrap-success");
        BootstrapInvitation invitation = bootstrap.requestFirstOwner("Bootstrap Tenant", approval).block();
        var intendedOwner = approval.intendedOwner();

        StepVerifier.create(bootstrap.redeem(invitation.oneTimeToken(),
                        new AuthenticatedIdentity(ISSUER, "wrong-owner-subject")))
                .expectError(ForbiddenMembershipException.class)
                .verify();
        assertThat(tenantStatus(invitation.tenantId())).isEqualTo("PENDING_OWNER");

        var attempts = Flux.merge(
                        bootstrap.redeem(invitation.oneTimeToken(), intendedOwner)
                                .map(ignored -> "redeemed")
                                .onErrorResume(ForbiddenMembershipException.class, ignored -> Mono.just("denied")),
                        bootstrap.redeem(invitation.oneTimeToken(), intendedOwner)
                                .map(ignored -> "redeemed")
                                .onErrorResume(ForbiddenMembershipException.class, ignored -> Mono.just("denied")))
                .collectList()
                .block();
        assertThat(attempts).containsExactlyInAnyOrder("redeemed", "denied");
        assertThat(tenantStatus(invitation.tenantId())).isEqualTo("ACTIVE");
        assertThat(tenantRoleAssignmentCount(invitation.tenantId(), TenantRole.TENANT_OWNER.name())).isEqualTo(1L);
        assertThat(permissionResolver.currentPermissions(intendedOwner, invitation.tenantId()).collectList().block())
                .containsExactly("employee.read.basic", "employment.manage");
        assertThat(tenantBootstrapAuditCount(invitation.tenantId())).isEqualTo(4L);

        StepVerifier.create(bootstrap.redeem(invitation.oneTimeToken(), intendedOwner))
                .expectError(ForbiddenMembershipException.class)
                .verify();
    }

    @Test
    void bootstrapExpiryAndMembershipFailureLeaveNoPartialActivation() {
        BootstrapOwnerService bootstrap = bootstrapService();
        BootstrapApproval expiredApproval = bootstrapApproval("bootstrap-expired");
        BootstrapInvitation expired = bootstrap.requestFirstOwner("Expired Tenant", expiredApproval).block();
        databaseClient.sql("""
                        UPDATE tenant_owner_invitation
                        SET expires_at = statement_timestamp() - interval '1 second'
                        WHERE invitation_id = :invitation
                        """)
                .bind("invitation", expired.invitationId()).fetch().rowsUpdated().block();
        StepVerifier.create(bootstrap.redeem(expired.oneTimeToken(), expiredApproval.intendedOwner()))
                .expectError(ForbiddenMembershipException.class)
                .verify();
        assertThat(tenantStatus(expired.tenantId())).isEqualTo("PENDING_OWNER");

        BootstrapApproval conflictApproval = bootstrapApproval("bootstrap-conflict");
        BootstrapInvitation conflict = bootstrap.requestFirstOwner("Conflict Tenant", conflictApproval).block();
        String identityId = "01ARZ3NDEKTSV4RRFFQ69G5FC2";
        databaseClient.sql("""
                        INSERT INTO user_identity (identity_id, issuer, subject)
                        VALUES (:id, :issuer, :subject)
                        """)
                .bind("id", identityId)
                .bind("issuer", conflictApproval.intendedOwner().issuer())
                .bind("subject", conflictApproval.intendedOwner().subject())
                .fetch().rowsUpdated().block();
        insertMembershipFor(identityId, MEMBERSHIP_TARGET, conflict.tenantId());

        StepVerifier.create(bootstrap.redeem(conflict.oneTimeToken(), conflictApproval.intendedOwner()))
                .expectError()
                .verify();
        assertThat(tenantStatus(conflict.tenantId())).isEqualTo("PENDING_OWNER");
        assertThat(invitationStatus(conflict.invitationId())).isEqualTo("PENDING");
        assertThat(tenantRoleAssignmentCount(conflict.tenantId(), TenantRole.TENANT_OWNER.name())).isZero();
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
    void statusAllowListsAndRestrictedRoleForeignKeyRejectUnsafeDatabaseChanges() {
        StepVerifier.create(databaseClient.sql("""
                        INSERT INTO tenant (tenant_id, name, status)
                        VALUES ('01ARZ3NDEKTSV4RRFFQ69G5FD1', 'Invalid status probe', 'UNKNOWN')
                        """)
                .fetch().rowsUpdated())
                .expectError()
                .verify();

        StepVerifier.create(databaseClient.sql("""
                        INSERT INTO organisation (organisation_id, tenant_id, business_key, legal_name, status)
                        VALUES ('01ARZ3NDEKTSV4RRFFQ69G5FD2', :tenant, 'INVALID-STATUS', 'Invalid status probe', 'UNKNOWN')
                        """)
                .bind("tenant", TENANT_A)
                .fetch().rowsUpdated())
                .expectError()
                .verify();

        StepVerifier.create(databaseClient.sql("""
                        UPDATE tenant_membership SET status = 'UNKNOWN' WHERE membership_id = :membership
                        """)
                .bind("membership", MEMBERSHIP_A)
                .fetch().rowsUpdated())
                .expectError()
                .verify();

        StepVerifier.create(databaseClient.sql("""
                        INSERT INTO organisation (organisation_id, tenant_id, business_key, legal_name)
                        VALUES ('01ARZ3NDEKTSV4RRFFQ69G5FC4', '01ARZ3NDEKTSV4RRFFQ69G5FC5', 'NO-TENANT', 'Invalid tenant')
                        """)
                .fetch().rowsUpdated())
                .expectError()
                .verify();

        databaseClient.sql("""
                        INSERT INTO organisation (organisation_id, tenant_id, business_key, legal_name)
                        VALUES ('01ARZ3NDEKTSV4RRFFQ69G5FC6', :tenant, 'DUPLICATE-BUSINESS-KEY', 'First legal entity')
                        """)
                .bind("tenant", TENANT_A).fetch().rowsUpdated().block();
        StepVerifier.create(databaseClient.sql("""
                        INSERT INTO organisation (organisation_id, tenant_id, business_key, legal_name)
                        VALUES ('01ARZ3NDEKTSV4RRFFQ69G5FC7', :tenant, 'DUPLICATE-BUSINESS-KEY', 'Second legal entity')
                        """)
                .bind("tenant", TENANT_A)
                .fetch().rowsUpdated())
                .expectError()
                .verify();

        StepVerifier.create(databaseClient.sql("DELETE FROM tenant_membership WHERE membership_id = :membership")
                        .bind("membership", MEMBERSHIP_A)
                        .fetch().rowsUpdated())
                .expectError()
                .verify();

        assertThat(roleAssignmentCount(MEMBERSHIP_A, "HR_MANAGER")).isEqualTo(1L);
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
        databaseClient.sql("""
                        INSERT INTO organisation (organisation_id, tenant_id, business_key, legal_name)
                        VALUES ('01ARZ3NDEKTSV4RRFFQ69G5FC3', :tenant, 'A-ORG-2', 'Tenant A Organisation 2')
                        """)
                .bind("tenant", TENANT_A).fetch().rowsUpdated().block();

        var context = new ValidatedTenantContext(
                new AuthenticatedIdentity(ISSUER, SUBJECT), TENANT_A, java.util.Set.of(),
                java.util.Set.of("ORGANISATION_READ"));
        var organisations = organisationQueryService.activeOrganisations(context).collectList().block();

        assertThat(organisations).hasSize(2);
        assertThat(organisations).allSatisfy(organisation ->
                assertThat(organisation.tenantId().value()).isEqualTo(TENANT_A));
        StepVerifier.create(organisationQueryService.activeOrganisations(
                        new ValidatedTenantContext(context.identity(), TENANT_A, java.util.Set.of(), java.util.Set.of())))
                .expectError(org.springframework.web.server.ResponseStatusException.class)
                .verify();
    }

    @Test
    void personAndEmploymentCreateUseTenantOwnedReferencesAndAppendActorOnlyAudit() {
        var ids = new com.zimesfield.people.shared.identifier.UlidGenerator();
        String organisationA = ids.next().value();
        String organisationB = ids.next().value();
        databaseClient.sql("INSERT INTO organisation (organisation_id, tenant_id, business_key, legal_name) VALUES (:id, :tenant, 'ORG-A', 'Org A')")
                .bind("id", organisationA).bind("tenant", TENANT_A).fetch().rowsUpdated().block();
        databaseClient.sql("INSERT INTO organisation (organisation_id, tenant_id, business_key, legal_name) VALUES (:id, :tenant, 'ORG-B', 'Org B')")
                .bind("id", organisationB).bind("tenant", TENANT_B).fetch().rowsUpdated().block();

        var contextA = new ValidatedTenantContext(new AuthenticatedIdentity(ISSUER, SUBJECT), TENANT_A,
                java.util.Set.of("HR_MANAGER"), java.util.Set.of("person.create", "employee.read.basic", "employment.manage"));
        var contextB = new ValidatedTenantContext(new AuthenticatedIdentity(ISSUER, SUBJECT), TENANT_B,
                java.util.Set.of(), java.util.Set.of("person.create", "employee.read.basic", "employment.manage"));
        var personA = personService.create(contextA, "  Zoë-Marie  ", " O’Neil ",
                "  Work.Name@EXAMPLE.COM  ", "+2348012345678").block();
        var personB = personService.create(contextB, "Tenant", "B", null, null).block();
        assertThat(personA.firstName()).isEqualTo("Zoë-Marie");
        assertThat(personA.lastName()).isEqualTo("O’Neil");
        assertThat(personA.workEmail()).isEqualTo("Work.Name@example.com");
        assertThat(personA.status().name()).isEqualTo("ACTIVE");
        assertThat(personB.workEmail()).isNull();

        var startDate = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Lagos"));
        var employment = employmentService.create(contextA, personA.id().value(), organisationA, startDate).block();
        assertThat(employment.status().name()).isEqualTo("ACTIVE");
        assertThat(employment.startDate()).isEqualTo(startDate);
        StepVerifier.create(employmentService.create(contextA, personA.id().value(), organisationA, startDate))
                .expectErrorSatisfies(error -> assertThat(error)
                        .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                        .extracting("statusCode").isEqualTo(org.springframework.http.HttpStatus.CONFLICT))
                .verify();
        StepVerifier.create(employmentService.create(contextA, personA.id().value(), organisationB, startDate))
                .expectErrorSatisfies(error -> assertThat(error)
                        .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                        .extracting("statusCode").isEqualTo(org.springframework.http.HttpStatus.NOT_FOUND))
                .verify();

        assertThat(personService.list(contextA).collectList().block()).extracting(person -> person.id().value())
                .containsExactly(personA.id().value());
        assertThat(employmentService.list(contextA).collectList().block()).extracting(row -> row.id().value())
                .containsExactly(employment.id().value());
        assertThat(databaseClient.sql("SELECT count(*) FROM person_audit WHERE person_id = :id AND actor_issuer = :issuer AND actor_subject = :subject")
                .bind("id", personA.id().value()).bind("issuer", ISSUER).bind("subject", SUBJECT)
                .map((row, metadata) -> row.get(0, Long.class)).one().block()).isEqualTo(1L);
        assertThat(databaseClient.sql("SELECT count(*) FROM employment_audit WHERE employment_id = :id AND actor_issuer = :issuer AND actor_subject = :subject")
                .bind("id", employment.id().value()).bind("issuer", ISSUER).bind("subject", SUBJECT)
                .map((row, metadata) -> row.get(0, Long.class)).one().block()).isEqualTo(1L);
        assertThat(databaseClient.sql("SELECT request_id FROM person_audit WHERE person_id = :id")
                .bind("id", personA.id().value()).map((row, metadata) -> row.get(0, String.class)).one().block())
                .isEqualTo(contextA.requestId());
        assertThat(databaseClient.sql("SELECT request_id FROM employment_audit WHERE employment_id = :id")
                .bind("id", employment.id().value()).map((row, metadata) -> row.get(0, String.class)).one().block())
                .isEqualTo(contextA.requestId());
    }

    @Test
    void personCreatePermissionIsExplicitAndNotGrantedByOwnerRole() {
        var deniedContext = new ValidatedTenantContext(new AuthenticatedIdentity(ISSUER, SUBJECT), TENANT_A,
                java.util.Set.of("TENANT_OWNER"), java.util.Set.of());
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        personService.create(deniedContext, "A", "B", null, null))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);

        insertIdentityAndMembership("owner-permission-probe", "01ARZ3NDEKTSV4RRFFQ69G5FD3");
        databaseClient.sql("INSERT INTO membership_role (membership_id, tenant_id, role) VALUES (:membership, :tenant, 'TENANT_OWNER')")
                .bind("membership", "01ARZ3NDEKTSV4RRFFQ69G5FD3").bind("tenant", TENANT_A)
                .fetch().rowsUpdated().block();
        StepVerifier.create(permissionResolver.currentPermissions(
                        new AuthenticatedIdentity(ISSUER, "owner-permission-probe"), TENANT_A))
                .expectNext("employee.read.basic")
                .expectNext("employment.manage")
                .verifyComplete();
    }

    @Test
    void personCreateEndpointDeniesTenantOwnerWithoutExplicitPermission() {
        insertIdentityAndMembership("owner-api-probe", "01ARZ3NDEKTSV4RRFFQ69G5FD3");
        databaseClient.sql("INSERT INTO membership_role (membership_id, tenant_id, role) VALUES (:membership, :tenant, 'TENANT_OWNER')")
                .bind("membership", "01ARZ3NDEKTSV4RRFFQ69G5FD3").bind("tenant", TENANT_A)
                .fetch().rowsUpdated().block();

        authenticatedClient("owner-api-probe").post().uri("/api/v1/tenants/people")
                .header("X-Tenant-ID", TENANT_A)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .bodyValue("{\"firstName\":\"Owner\",\"lastName\":\"Probe\"}")
                .exchange().expectStatus().isForbidden();
    }

    @Test
    void employmentDateValidationRejectsFutureStartAndReturnsNotFoundForMissingReferences() {
        var context = new ValidatedTenantContext(new AuthenticatedIdentity(ISSUER, SUBJECT), TENANT_A,
                java.util.Set.of("HR_MANAGER"), java.util.Set.of("employment.manage"));
        var tomorrow = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Lagos")).plusDays(1);
        StepVerifier.create(employmentService.create(context, "01ARZ3NDEKTSV4RRFFQ69G5FD4",
                        "01ARZ3NDEKTSV4RRFFQ69G5FD5", tomorrow))
                .expectError(org.springframework.web.server.ResponseStatusException.class)
                .verify();
        StepVerifier.create(employmentService.create(context, "01ARZ3NDEKTSV4RRFFQ69G5FD4",
                        "01ARZ3NDEKTSV4RRFFQ69G5FD5", tomorrow.minusDays(2)))
                .expectErrorSatisfies(error -> assertThat(error)
                        .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                        .extracting("statusCode").isEqualTo(org.springframework.http.HttpStatus.NOT_FOUND))
                .verify();
    }

    @Test
    void rawEmploymentWritesCannotReferenceAnotherTenantsPersonOrOrganisation() {
        var ids = new com.zimesfield.people.shared.identifier.UlidGenerator();
        String orgA = ids.next().value();
        String orgB = ids.next().value();
        databaseClient.sql("INSERT INTO organisation (organisation_id, tenant_id, business_key, legal_name) VALUES (:id, :tenant, 'FK-A', 'A')")
                .bind("id", orgA).bind("tenant", TENANT_A).fetch().rowsUpdated().block();
        databaseClient.sql("INSERT INTO organisation (organisation_id, tenant_id, business_key, legal_name) VALUES (:id, :tenant, 'FK-B', 'B')")
                .bind("id", orgB).bind("tenant", TENANT_B).fetch().rowsUpdated().block();
        var personA = personService.create(new ValidatedTenantContext(new AuthenticatedIdentity(ISSUER, SUBJECT),
                TENANT_A, java.util.Set.of("HR_MANAGER"), java.util.Set.of("person.create")), "A", "A", null, null).block();
        var personB = personService.create(new ValidatedTenantContext(new AuthenticatedIdentity(ISSUER, SUBJECT),
                TENANT_B, java.util.Set.of(), java.util.Set.of("person.create")), "B", "B", null, null).block();

        StepVerifier.create(insertRawEmployment(ids.next().value(), TENANT_A, personB.id().value(), orgA))
                .expectErrorSatisfies(error -> assertSqlState(error, "23503")).verify();
        StepVerifier.create(insertRawEmployment(ids.next().value(), TENANT_A, personA.id().value(), orgB))
                .expectErrorSatisfies(error -> assertSqlState(error, "23503")).verify();
    }

    @Test
    void rawEmploymentWritesEnforceStatusAndEndDate() {
        var ids = new com.zimesfield.people.shared.identifier.UlidGenerator();
        String orgId = ids.next().value();
        databaseClient.sql("INSERT INTO organisation (organisation_id, tenant_id, business_key, legal_name) VALUES (:id, :tenant, 'DATES', 'Dates')")
                .bind("id", orgId).bind("tenant", TENANT_A).fetch().rowsUpdated().block();
        var context = new ValidatedTenantContext(new AuthenticatedIdentity(ISSUER, SUBJECT), TENANT_A,
                java.util.Set.of("HR_MANAGER"), java.util.Set.of("person.create"));
        var person = personService.create(context, "Employment", "Dates", null, null).block();
        var start = java.time.LocalDate.of(2020, 1, 1);

        for (String status : java.util.List.of("ACTIVE", "ENDED", "UNKNOWN")) {
            var end = status.equals("ENDED") ? null : start;
            StepVerifier.create(insertEmploymentWithDates(ids.next().value(), person.id().value(), orgId, status, start, end))
                    .expectErrorSatisfies(error -> assertSqlState(error, "23514")).verify();
        }
        StepVerifier.create(insertEmploymentWithDates(ids.next().value(), person.id().value(), orgId, "ENDED", start, start.minusDays(1)))
                .expectErrorSatisfies(error -> assertSqlState(error, "23514")).verify();
        StepVerifier.create(insertEmploymentWithDates(ids.next().value(), person.id().value(), orgId, "ENDED", start, start))
                .expectNext(1L).verifyComplete();
        StepVerifier.create(insertRawEmployment(ids.next().value(), TENANT_A, person.id().value(), orgId))
                .expectNext(1L).verifyComplete();
    }

    private Mono<Long> insertEmploymentWithDates(String id, String person, String organisation, String status,
                                                java.time.LocalDate start, java.time.LocalDate end) {
        var insert = databaseClient.sql("""
                        INSERT INTO employment (employment_id, tenant_id, person_id, organisation_id,
                            start_date, end_date, status, created_by_issuer, created_by_subject)
                        VALUES (:id, :tenant, :person, :organisation, :start, :end, :status, :issuer, :subject)
                        """)
                .bind("id", id).bind("tenant", TENANT_A).bind("person", person).bind("organisation", organisation)
                .bind("start", start).bind("status", status).bind("issuer", ISSUER).bind("subject", SUBJECT);
        return (end == null ? insert.bindNull("end", java.time.LocalDate.class) : insert.bind("end", end))
                .fetch().rowsUpdated();
    }

    private void assertSqlState(Throwable error, String sqlState) {
        assertThat(error).hasRootCauseInstanceOf(R2dbcException.class);
        Throwable cause = error;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        assertThat(((R2dbcException) cause).getSqlState()).isEqualTo(sqlState);
    }

    @Test
    void concurrentActiveEmploymentInsertsAreSerializedByTheUniqueIndex() {
        var ids = new com.zimesfield.people.shared.identifier.UlidGenerator();
        String orgId = ids.next().value();
        databaseClient.sql("INSERT INTO organisation (organisation_id, tenant_id, business_key, legal_name) VALUES (:id, :tenant, 'CONCURRENT', 'Concurrent')")
                .bind("id", orgId).bind("tenant", TENANT_A).fetch().rowsUpdated().block();
        var context = new ValidatedTenantContext(new AuthenticatedIdentity(ISSUER, SUBJECT), TENANT_A,
                java.util.Set.of("HR_MANAGER"), java.util.Set.of("person.create"));
        var person = personService.create(context, "Concurrent", "Probe", null, null).block();
        var options = ConnectionFactoryOptions.builder()
                .option(ConnectionFactoryOptions.DRIVER, "postgresql")
                .option(ConnectionFactoryOptions.HOST, POSTGRES.getHost())
                .option(ConnectionFactoryOptions.PORT, POSTGRES.getFirstMappedPort())
                .option(ConnectionFactoryOptions.DATABASE, POSTGRES.getDatabaseName())
                .option(ConnectionFactoryOptions.USER, POSTGRES.getUsername())
                .option(ConnectionFactoryOptions.PASSWORD, POSTGRES.getPassword())
                .build();
        DatabaseClient independentConnections = DatabaseClient.create(ConnectionFactories.get(options));
        var first = insertRawEmployment(independentConnections, ids.next().value(), TENANT_A,
                person.id().value(), orgId).materialize();
        var second = insertRawEmployment(independentConnections, ids.next().value(), TENANT_A,
                person.id().value(), orgId).materialize();
        var outcomes = Mono.zip(first, second).block();

        assertThat(java.util.stream.Stream.of(outcomes.getT1(), outcomes.getT2())
                .filter(reactor.core.publisher.Signal::isOnNext).count()).isEqualTo(1);
        assertThat(java.util.stream.Stream.of(outcomes.getT1(), outcomes.getT2())
                .filter(reactor.core.publisher.Signal::isOnError).count()).isEqualTo(1);
        assertSqlState(outcomes.getT1().isOnError() ? outcomes.getT1().getThrowable() : outcomes.getT2().getThrowable(),
                "23505");
        assertThat(databaseClient.sql("SELECT count(*) FROM employment WHERE tenant_id = :tenant AND person_id = :person AND status = 'ACTIVE'")
                .bind("tenant", TENANT_A).bind("person", person.id().value())
                .map((row, metadata) -> row.get(0, Long.class)).one().block()).isEqualTo(1L);
    }

    @Test
    void auditInsertFailureRollsBackBusinessWrite() {
        var ids = new com.zimesfield.people.shared.identifier.UlidGenerator();
        String orgId = ids.next().value();
        databaseClient.sql("INSERT INTO organisation (organisation_id, tenant_id, business_key, legal_name) VALUES (:id, :tenant, 'ROLLBACK', 'Rollback')")
                .bind("id", orgId).bind("tenant", TENANT_A).fetch().rowsUpdated().block();
        var context = new ValidatedTenantContext(new AuthenticatedIdentity(ISSUER, SUBJECT), TENANT_A,
                java.util.Set.of("HR_MANAGER"), java.util.Set.of("person.create", "employment.manage"));
        var person = personService.create(context, "Rollback", "Probe", null, null).block();
        databaseClient.sql("CREATE FUNCTION reject_employment_audit() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'audit rejected'; END $$")
                .fetch().rowsUpdated().block();
        databaseClient.sql("CREATE TRIGGER reject_employment_audit BEFORE INSERT ON employment_audit FOR EACH ROW EXECUTE FUNCTION reject_employment_audit()")
                .fetch().rowsUpdated().block();
        try {
            StepVerifier.create(employmentService.create(context, person.id().value(), orgId,
                            java.time.LocalDate.now(java.time.ZoneId.of("Africa/Lagos"))))
                    .expectError().verify();
            assertThat(databaseClient.sql("SELECT count(*) FROM employment WHERE person_id = :person")
                    .bind("person", person.id().value()).map((row, metadata) -> row.get(0, Long.class)).one().block())
                    .isZero();
        } finally {
            databaseClient.sql("DROP TRIGGER IF EXISTS reject_employment_audit ON employment_audit").fetch().rowsUpdated().block();
            databaseClient.sql("DROP FUNCTION IF EXISTS reject_employment_audit()").fetch().rowsUpdated().block();
        }
    }

    @Test
    void failedBusinessTransactionRollsBackPersonAndItsAudit() {
        var context = new ValidatedTenantContext(new AuthenticatedIdentity(ISSUER, SUBJECT), TENANT_A,
                java.util.Set.of("HR_MANAGER"), java.util.Set.of("person.create"));
        var failure = new IllegalStateException("Business transaction failed after the audit insert");
        StepVerifier.create(transactions.transactional(
                        personService.create(context, "Rolled", "Back", null, null)
                                .then(Mono.error(failure))))
                .expectErrorMatches(error -> error == failure).verify();
        assertThat(databaseClient.sql("SELECT count(*) FROM person WHERE tenant_id = :tenant")
                .bind("tenant", TENANT_A).map((row, metadata) -> row.get(0, Long.class)).one().block()).isZero();
        assertThat(databaseClient.sql("SELECT count(*) FROM person_audit WHERE request_id = :id")
                .bind("id", context.requestId()).map((row, metadata) -> row.get(0, Long.class)).one().block()).isZero();
    }

    private Mono<Long> insertRawEmployment(String id, String tenant, String person, String organisation) {
        return insertRawEmployment(databaseClient, id, tenant, person, organisation);
    }

    private Mono<Long> insertRawEmployment(DatabaseClient client, String id, String tenant, String person,
                                           String organisation) {
        return client.sql("""
                        INSERT INTO employment (employment_id, tenant_id, person_id, organisation_id, start_date,
                            status, created_by_issuer, created_by_subject)
                        VALUES (:id, :tenant, :person, :organisation, CURRENT_DATE, 'ACTIVE', :issuer, :subject)
                        """)
                .bind("id", id).bind("tenant", tenant).bind("person", person).bind("organisation", organisation)
                .bind("issuer", ISSUER).bind("subject", SUBJECT).fetch().rowsUpdated();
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
    void cancellationClearsTransactionLocalTenantStateBeforeConnectionReuse() {
        StepVerifier.create(tenantTransactions.execute(TENANT_A, () -> Mono.never()))
                .thenCancel()
                .verify();
        assertThat(currentTenantOutsideTransaction().block()).isNullOrEmpty();
        assertThat(currentTenantInTransaction(TENANT_B).block()).isEqualTo(TENANT_B);
        assertThat(currentTenantOutsideTransaction().block()).isNullOrEmpty();
    }

    @Test
    void runtimeRoleCannotRewriteAuditHistoryAndRlsRemainsDisabled() {
        var probe = databaseClient.sql("""
                        SELECT has_table_privilege('people_app_runtime', 'membership_role_audit', 'SELECT') AS can_select,
                               has_table_privilege('people_app_runtime', 'membership_role_audit', 'INSERT') AS can_insert,
                               has_table_privilege('people_app_runtime', 'membership_role_audit', 'UPDATE') AS can_update,
                               has_table_privilege('people_app_runtime', 'membership_role_audit', 'DELETE') AS can_delete,
                               has_database_privilege('people_app_runtime', current_database(), 'CREATE') AS can_create_schema,
                               EXISTS (SELECT 1 FROM pg_class WHERE relrowsecurity AND relname IN
                                   ('user_identity', 'tenant', 'organisation', 'tenant_membership', 'membership_role')) AS rls_enabled,
                               EXISTS (SELECT 1 FROM pg_policies WHERE tablename IN
                                   ('user_identity', 'tenant', 'organisation', 'tenant_membership', 'membership_role')) AS policies_present
                        """)
                .map((row, metadata) -> new DatabaseSecurityProbe(
                        row.get("can_select", Boolean.class),
                        row.get("can_insert", Boolean.class),
                        row.get("can_update", Boolean.class),
                        row.get("can_delete", Boolean.class),
                        row.get("can_create_schema", Boolean.class),
                        row.get("rls_enabled", Boolean.class),
                        row.get("policies_present", Boolean.class)))
                .one().block();

        assertThat(probe.canSelectAudit()).isTrue();
        assertThat(probe.canInsertAudit()).isTrue();
        assertThat(probe.canUpdateAudit()).isFalse();
        assertThat(probe.canDeleteAudit()).isFalse();
        assertThat(probe.canCreateSchema()).isFalse();
        assertThat(probe.rlsEnabled()).isFalse();
        assertThat(probe.policiesPresent()).isFalse();

        for (String auditTable : java.util.List.of("person_audit", "employment_audit")) {
            assertThat(tablePrivilege(auditTable, "SELECT")).as(auditTable + " select").isTrue();
            assertThat(tablePrivilege(auditTable, "INSERT")).as(auditTable + " insert").isTrue();
            assertThat(tablePrivilege(auditTable, "UPDATE")).as(auditTable + " update").isFalse();
            assertThat(tablePrivilege(auditTable, "DELETE")).as(auditTable + " delete").isFalse();
        }

        for (String auditTable : java.util.List.of("person_audit", "employment_audit")) {
            StepVerifier.create(asRuntimeRole(databaseClient.sql("SELECT count(*) FROM " + auditTable)
                            .map((row, metadata) -> row.get(0, Long.class)).one()))
                    .expectNext(0L).verifyComplete();
            StepVerifier.create(asRuntimeRole(databaseClient.sql("UPDATE " + auditTable + " SET request_id = 'tampered'")
                            .fetch().rowsUpdated()))
                    .expectErrorSatisfies(error -> assertSqlState(error, "42501")).verify();
            StepVerifier.create(asRuntimeRole(databaseClient.sql("DELETE FROM " + auditTable).fetch().rowsUpdated()))
                    .expectErrorSatisfies(error -> assertSqlState(error, "42501")).verify();
        }

        Mono<Void> appendAudit = databaseClient.sql("""
                        INSERT INTO membership_role_audit
                            (event_id, membership_id, tenant_id, role, action,
                             actor_issuer, actor_subject, request_id)
                        VALUES ('01ARZ3NDEKTSV4RRFFQ69G5FD0', :membership, :tenant, 'HR_MANAGER', 'GRANTED',
                                :issuer, 'runtime-role-probe', 'runtime-role-probe')
                        """)
                .bind("membership", MEMBERSHIP_A)
                .bind("tenant", TENANT_A)
                .bind("issuer", ISSUER)
                .fetch().rowsUpdated().then();
        StepVerifier.create(asRuntimeRole(appendAudit))
                .verifyComplete();

        Mono<Long> readAudit = databaseClient.sql("""
                        SELECT count(*) FROM membership_role_audit WHERE request_id = 'runtime-role-probe'
                        """)
                .map((row, metadata) -> row.get(0, Long.class))
                .one();
        StepVerifier.create(asRuntimeRole(readAudit))
                .expectNext(1L)
                .verifyComplete();

        StepVerifier.create(asRuntimeRole(databaseClient.sql("""
                        UPDATE membership_role_audit SET request_id = 'tampered'
                        WHERE request_id = 'runtime-role-probe'
                        """).fetch().rowsUpdated().then()))
                .expectError()
                .verify();
        StepVerifier.create(asRuntimeRole(databaseClient.sql("""
                        DELETE FROM membership_role_audit WHERE request_id = 'runtime-role-probe'
                        """).fetch().rowsUpdated().then()))
                .expectError()
                .verify();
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
    void multiRowTimestampTriggersUseOneUtcInstantRegardlessOfSessionTimezone() {
        var timestamps = databaseClient.sql("SET LOCAL TIME ZONE 'Pacific/Auckland'")
                .fetch().rowsUpdated()
                .then(databaseClient.sql("""
                                UPDATE tenant SET updated_by = :actor
                                WHERE tenant_id IN (:tenantA, :tenantB)
                                RETURNING updated_at, updated_by
                                """)
                        .bind("actor", IDENTITY_ID)
                        .bind("tenantA", TENANT_A)
                        .bind("tenantB", TENANT_B)
                        .map((row, metadata) -> new AuditTimestamp(
                                row.get("updated_at", java.time.OffsetDateTime.class),
                                row.get("updated_by", String.class)))
                        .all()
                        .collectList())
                .as(transactions::transactional)
                .block();

        assertThat(timestamps).hasSize(2);
        assertThat(timestamps).extracting(value -> value.updatedAt().toInstant()).containsOnly(
                timestamps.getFirst().updatedAt().toInstant());
        assertThat(timestamps).extracting(AuditTimestamp::updatedBy).containsOnly(IDENTITY_ID);
    }

    @Test
    void springSecurityPipelineValidatesTenantHeaderBeforeTenantScopedHandler() {
        WebTestClient client = authenticatedClient();
        client.get().uri("/api/v1/tenants/probe")
                .header("X-Tenant-ID", TENANT_A)
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class).isEqualTo(TENANT_A);
    }

    @Test
    void personApiReturnsProblemDetailsForInvalidRequest() {
        authenticatedClient().post().uri("/api/v1/tenants/people")
                .header("X-Tenant-ID", TENANT_A)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .bodyValue("{\"firstName\":\" \",\"lastName\":\"Valid\"}")
                .exchange()
                .expectStatus().isBadRequest()
                .expectHeader().contentType("application/problem+json")
                .expectBody()
                .jsonPath("$.status").isEqualTo(400)
                .jsonPath("$.title").exists();
    }

    @Test
    void openApiDocumentsPhase2RequestResponseAndSecurityContracts() {
        for (String resource : java.util.List.of("people", "employments")) {
            String path = "$.paths['/api/v1/tenants/" + resource + "']";
            authenticatedClient().get().uri("/v3/api-docs")
                    .exchange()
                    .expectStatus().isOk()
                    .expectBody()
                    .jsonPath(path + ".post.requestBody.content['application/json'].schema").exists()
                    .jsonPath(path + ".post.responses['201'].content['application/json'].schema").exists()
                    .jsonPath(path + ".post.responses['400'].content['application/problem+json'].schema").exists()
                    .jsonPath(path + ".post.parameters[0].name").isEqualTo("X-Tenant-ID")
                    .jsonPath(path + ".post.parameters[0].required").isEqualTo(true)
                    .jsonPath(path + ".post.security[0].bearerAuth").isArray()
                    .jsonPath(path + ".get.security[0].bearerAuth").isArray()
                    .jsonPath("$.components.securitySchemes.bearerAuth.scheme").isEqualTo("bearer");
        }
    }

    @Test
    void peopleEndpointsRejectMissingMembershipAndMissingPermissionsIndependently() {
        for (String resource : java.util.List.of("people", "employments")) {
            String path = "/api/v1/tenants/" + resource;
            authenticatedClient("no-membership").get().uri(path)
                    .header("X-Tenant-ID", TENANT_A)
                    .exchange().expectStatus().isForbidden()
                    .expectHeader().contentType("application/problem+json")
                    .expectBody().jsonPath("$.detail")
                    .isEqualTo("An active membership in the selected tenant is required.");
            authenticatedClient().get().uri(path)
                    .header("X-Tenant-ID", TENANT_B)
                    .exchange().expectStatus().isForbidden()
                    .expectHeader().contentType("application/problem+json")
                    .expectBody().jsonPath("$.status").isEqualTo(403);
        }
    }

    @Test
    void personCreateCorrelatesAuditAndListPaginationUsesStableOrdering() {
        var client = authenticatedClient();
        var created = client.post().uri("/api/v1/tenants/people")
                .header("X-Tenant-ID", TENANT_A)
                .header("X-Request-ID", "untrusted-request-id")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .bodyValue("{\"firstName\":\"Second\",\"lastName\":\"Zulu\"}")
                .exchange().expectStatus().isCreated()
                .expectHeader().valueMatches("X-Request-ID", "^[0-7][0-9A-HJKMNP-TV-Z]{25}$")
                .expectBody().returnResult();
        String requestId = created.getResponseHeaders().getFirst("X-Request-ID");
        StepVerifier.create(databaseClient.sql("SELECT count(*) FROM person_audit WHERE tenant_id = :tenant AND request_id = :id")
                        .bind("tenant", TENANT_A).bind("id", requestId)
                        .map((row, metadata) -> row.get(0, Long.class)).one())
                .expectNext(1L).verifyComplete();
        client.post().uri("/api/v1/tenants/people")
                .header("X-Tenant-ID", TENANT_A)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .bodyValue("{\"firstName\":\"First\",\"lastName\":\"Alpha\"}")
                .exchange().expectStatus().isCreated();

        client.get().uri("/api/v1/tenants/people?page=1&size=1")
                .header("X-Tenant-ID", TENANT_A)
                .exchange().expectStatus().isOk().expectBody()
                .jsonPath("$.length()").isEqualTo(1)
                .jsonPath("$[0].lastName").isEqualTo("Zulu");
    }

    @Test
    void employmentApiReturnsProblemDetailsForInvalidRequestAndPagination() {
        var client = authenticatedClient();
        client.post().uri("/api/v1/tenants/employments")
                .header("X-Tenant-ID", TENANT_A)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .bodyValue("""
                        {"personId":"invalid","organisationId":"%s","startDate":"2020-01-01"}
                        """.formatted(TENANT_A))
                .exchange().expectStatus().isBadRequest()
                .expectHeader().contentType("application/problem+json")
                .expectBody()
                .jsonPath("$.type").isEqualTo("https://zimesfield.com/problems/validation")
                .jsonPath("$.status").isEqualTo(400)
                .jsonPath("$.errors[0].field").isEqualTo("personId");

        for (String resource : java.util.List.of("people", "employments")) {
            client.get().uri("/api/v1/tenants/" + resource + "?size=101")
                    .header("X-Tenant-ID", TENANT_A)
                    .exchange().expectStatus().isBadRequest()
                    .expectHeader().contentType("application/problem+json")
                    .expectBody().jsonPath("$.status").isEqualTo(400);
        }
    }

    private WebTestClient authenticatedClient() {
        return authenticatedClient(SUBJECT);
    }

    private WebTestClient authenticatedClient(String subject) {
        return WebTestClient.bindToApplicationContext(applicationContext)
                .apply(SecurityMockServerConfigurers.springSecurity())
                .configureClient().build()
                .mutateWith(SecurityMockServerConfigurers.mockJwt().jwt(jwt -> jwt
                        .issuer(ISSUER).subject(subject)));
    }

    private boolean tablePrivilege(String table, String privilege) {
        return Boolean.TRUE.equals(databaseClient.sql("SELECT has_table_privilege('people_app_runtime', '" + table
                        + "', '" + privilege + "')")
                .map((row, metadata) -> row.get(0, Boolean.class)).one().block());
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ProbeConfiguration {
        @Bean
        TenantScopedProbeController tenantScopedProbeController() {
            return new TenantScopedProbeController();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class RoleAuthorizationTestConfiguration {
        @Bean
        StepUpAuthenticationVerifier stepUpAuthenticationVerifier() {
            return identity -> Mono.empty();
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
        StepVerifier.create(databaseClient.sql("SELECT count(*) FROM databasechangelog")
                        .map((row, metadata) -> row.get(0, Long.class))
                        .one())
                .expectNext(18L)
                .verifyComplete();

        String originalChecksum = databaseClient.sql("""
                        SELECT md5sum FROM databasechangelog WHERE id = '001-create-people-foundation'
                        """)
                .map((row, metadata) -> row.get("md5sum", String.class))
                .one().block();
        assertThat(originalChecksum).isNotBlank();
        char replacement = originalChecksum.charAt(originalChecksum.length() - 1) == '0' ? '1' : '0';
        String corruptedChecksum = originalChecksum.substring(0, originalChecksum.length() - 1) + replacement;
        databaseClient.sql("UPDATE databasechangelog SET md5sum = :checksum WHERE id = '001-create-people-foundation'")
                .bind("checksum", corruptedChecksum).fetch().rowsUpdated().block();

        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setURL(POSTGRES.getJdbcUrl());
        dataSource.setUser(POSTGRES.getUsername());
        dataSource.setPassword(POSTGRES.getPassword());
        SpringLiquibase liquibase = new SpringLiquibase();
        liquibase.setDataSource(dataSource);
        liquibase.setChangeLog("classpath:db/changelog/db.changelog-master.yaml");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(liquibase::afterPropertiesSet)
                    .hasStackTraceContaining("check sum");
        } finally {
            databaseClient.sql("UPDATE databasechangelog SET md5sum = :checksum WHERE id = '001-create-people-foundation'")
                    .bind("checksum", originalChecksum).fetch().rowsUpdated().block();
        }
    }

    private <T> Mono<T> asRuntimeRole(Mono<T> work) {
        return databaseClient.sql("SET LOCAL ROLE people_app_runtime")
                .fetch().rowsUpdated().then(work)
                .as(transactions::transactional);
    }

    private long roleAssignmentCount(String membershipId, String role) {
        return databaseClient.sql("""
                        SELECT count(*) FROM membership_role WHERE membership_id = :membership AND role = :role
                        """)
                .bind("membership", membershipId).bind("role", role)
                .map((row, metadata) -> row.get(0, Long.class)).one().block();
    }

    private long roleAuditCount(String requestId) {
        return databaseClient.sql("SELECT count(*) FROM membership_role_audit WHERE request_id = :requestId")
                .bind("requestId", requestId)
                .map((row, metadata) -> row.get(0, Long.class)).one().block();
    }

    private long tenantRoleAssignmentCount(String tenantId, String role) {
        return databaseClient.sql("SELECT count(*) FROM membership_role WHERE tenant_id = :tenant AND role = :role")
                .bind("tenant", tenantId).bind("role", role)
                .map((row, metadata) -> row.get(0, Long.class)).one().block();
    }

    private long tenantBootstrapAuditCount(String tenantId) {
        return databaseClient.sql("SELECT count(*) FROM tenant_bootstrap_audit WHERE tenant_id = :tenant")
                .bind("tenant", tenantId)
                .map((row, metadata) -> row.get(0, Long.class)).one().block();
    }

    private String tenantStatus(String tenantId) {
        return databaseClient.sql("SELECT status FROM tenant WHERE tenant_id = :tenant")
                .bind("tenant", tenantId)
                .map((row, metadata) -> row.get("status", String.class)).one().block();
    }

    private String invitationStatus(String invitationId) {
        return databaseClient.sql("SELECT status FROM tenant_owner_invitation WHERE invitation_id = :invitation")
                .bind("invitation", invitationId)
                .map((row, metadata) -> row.get("status", String.class)).one().block();
    }

    private BootstrapOwnerService bootstrapService() {
        BootstrapOperatorAuthorizer authorizer = new BootstrapOperatorAuthorizer() {
            @Override
            public Mono<Void> authorizeRequest(AuthenticatedIdentity requester, String requestReference) {
                return Mono.empty();
            }

            @Override
            public Mono<Void> authorizeApproval(AuthenticatedIdentity approver, String requestReference) {
                return Mono.empty();
            }
        };
        return new BootstrapOwnerService(databaseClient, transactions, authorizer,
                new com.zimesfield.people.shared.identifier.UlidGenerator());
    }

    private BootstrapApproval bootstrapApproval(String requestReference) {
        return new BootstrapApproval(
                new AuthenticatedIdentity(ISSUER, "operator-requester"),
                new AuthenticatedIdentity(ISSUER, "operator-approver"),
                new AuthenticatedIdentity(ISSUER, "bootstrap-owner-" + requestReference),
                requestReference);
    }

    private void insertIdentityAndMembership(String subject, String membershipId) {
        String identityId = membershipId;
        databaseClient.sql("INSERT INTO user_identity (identity_id, issuer, subject) VALUES (:id, :issuer, :subject)")
                .bind("id", identityId).bind("issuer", ISSUER).bind("subject", subject)
                .fetch().rowsUpdated().block();
        insertMembershipFor(identityId, membershipId, TENANT_A);
    }

    private void insertMembershipFor(String identityId, String membershipId, String tenantId) {
        databaseClient.sql("""
                        INSERT INTO tenant_membership (membership_id, tenant_id, identity_id)
                        VALUES (:membership, :tenant, :identity)
                        """)
                .bind("membership", membershipId).bind("tenant", tenantId).bind("identity", identityId)
                .fetch().rowsUpdated().block();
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

    private record DatabaseSecurityProbe(
            boolean canSelectAudit,
            boolean canInsertAudit,
            boolean canUpdateAudit,
            boolean canDeleteAudit,
            boolean canCreateSchema,
            boolean rlsEnabled,
            boolean policiesPresent) {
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
