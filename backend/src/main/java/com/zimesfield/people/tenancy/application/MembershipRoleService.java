package com.zimesfield.people.tenancy.application;

import com.zimesfield.people.identity.api.AuthenticatedIdentity;
import com.zimesfield.people.shared.identifier.UlidGenerator;
import com.zimesfield.people.tenancy.adapter.out.persistence.TenantTransactionExecutor;
import com.zimesfield.people.tenancy.domain.authorization.TenantRole;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

/** Changes the current role projection and its append-only audit in one tenant transaction. */
@Service
public class MembershipRoleService {

    private static final String ROLE_ADMINISTRATION = "MEMBERSHIP_ROLE_ADMINISTRATION";
    private static final String ROLE_APPROVAL = "MEMBERSHIP_ROLE_APPROVAL";

    private final DatabaseClient databaseClient;
    private final TenantPermissionResolver permissionResolver;
    private final TenantTransactionExecutor tenantTransactions;
    private final UlidGenerator ulids;
    private final ObjectProvider<StepUpAuthenticationVerifier> stepUpVerifier;
    private final boolean secondOwnerApprovalRequired;

    public MembershipRoleService(
            DatabaseClient databaseClient,
            TenantPermissionResolver permissionResolver,
            TenantTransactionExecutor tenantTransactions,
            UlidGenerator ulids,
            ObjectProvider<StepUpAuthenticationVerifier> stepUpVerifier,
            @Value("${zimesfield.tenancy.second-owner-approval-required:true}") boolean secondOwnerApprovalRequired) {
        this.databaseClient = databaseClient;
        this.permissionResolver = permissionResolver;
        this.tenantTransactions = tenantTransactions;
        this.ulids = ulids;
        this.stepUpVerifier = stepUpVerifier;
        this.secondOwnerApprovalRequired = secondOwnerApprovalRequired;
    }

    public Mono<Void> grant(
            AuthenticatedIdentity actor,
            AuthenticatedIdentity approver,
            String tenantId,
            String membershipId,
            TenantRole role,
            String requestId) {
        return tenantTransactions.execute(tenantId, () ->
                lockActiveTenant(tenantId)
                        .then(permissionResolver.requirePermission(actor, tenantId, ROLE_ADMINISTRATION))
                        .then(validateSecondApproval(actor, approver, tenantId, role))
                        .then(requireDifferentActiveMembership(actor, membershipId, tenantId))
                        .then(identityId(actor))
                        .flatMap(actorIdentityId -> databaseClient.sql("""
                                        INSERT INTO membership_role (membership_id, tenant_id, role, created_by)
                                        VALUES (:membershipId, :tenantId, :role, :actorId)
                                        ON CONFLICT (membership_id, role) DO NOTHING
                                        """)
                                .bind("membershipId", membershipId)
                                .bind("tenantId", tenantId)
                                .bind("role", role.name())
                                .bind("actorId", actorIdentityId)
                                .fetch().rowsUpdated()
                                .flatMap(inserted -> inserted == 0
                                        ? Mono.empty()
                                        : appendAudit(membershipId, tenantId, role, "GRANTED", actor,
                                                approver, requestId))));
    }

    public Mono<Void> revoke(
            AuthenticatedIdentity actor,
            AuthenticatedIdentity approver,
            String tenantId,
            String membershipId,
            TenantRole role,
            String requestId) {
        return tenantTransactions.execute(tenantId, () ->
                lockActiveTenant(tenantId)
                        .then(permissionResolver.requirePermission(actor, tenantId, ROLE_ADMINISTRATION))
                        .then(validateSecondApproval(actor, approver, tenantId, role))
                        .then(requireActiveMembership(membershipId, tenantId))
                        .then(protectFinalOwner(tenantId, membershipId, role))
                        .then(databaseClient.sql("""
                                        DELETE FROM membership_role
                                        WHERE membership_id = :membershipId
                                          AND tenant_id = :tenantId
                                          AND role = :role
                                        """)
                                .bind("membershipId", membershipId)
                                .bind("tenantId", tenantId)
                                .bind("role", role.name())
                                .fetch().rowsUpdated())
                        .flatMap(deleted -> deleted == 0
                                ? Mono.empty()
                                        : appendAudit(membershipId, tenantId, role, "REVOKED", actor,
                                        approver, requestId)));
    }

    private Mono<Void> validateSecondApproval(
            AuthenticatedIdentity actor,
            AuthenticatedIdentity approver,
            String tenantId,
            TenantRole role) {
        boolean privilegedRole = role == TenantRole.TENANT_OWNER || role == TenantRole.TENANT_ADMIN;
        if (!privilegedRole) {
            return Mono.empty();
        }
        StepUpAuthenticationVerifier verifier = stepUpVerifier.getIfAvailable();
        if (verifier == null) {
            return Mono.error(new ForbiddenPermissionException("STEP_UP_AUTHENTICATION"));
        }
        Mono<Void> actorStepUp = verifier.requireStepUp(actor);
        if (!secondOwnerApprovalRequired) {
            return actorStepUp;
        }
        if (approver == null || actor.equals(approver)) {
            return Mono.error(new ForbiddenPermissionException(ROLE_APPROVAL));
        }
        return Mono.when(actorStepUp,
                        permissionResolver.requirePermission(approver, tenantId, ROLE_APPROVAL),
                        verifier.requireStepUp(approver))
                .then();
    }

    private Mono<Void> requireActiveMembership(String membershipId, String tenantId) {
        return databaseClient.sql("""
                        SELECT 1 FROM tenant_membership
                        WHERE membership_id = :membershipId AND tenant_id = :tenantId AND status = 'ACTIVE'
                        """)
                .bind("membershipId", membershipId)
                .bind("tenantId", tenantId)
                .fetch().first()
                .switchIfEmpty(Mono.error(new ForbiddenMembershipException()))
                .then();
    }

    private Mono<Void> requireDifferentActiveMembership(
            AuthenticatedIdentity actor,
            String membershipId,
            String tenantId) {
        return databaseClient.sql("""
                        SELECT 1
                        FROM tenant_membership tm
                        JOIN user_identity target_identity ON target_identity.identity_id = tm.identity_id
                        WHERE tm.membership_id = :membershipId
                          AND tm.tenant_id = :tenantId
                          AND tm.status = 'ACTIVE'
                          AND (target_identity.issuer, target_identity.subject) <> (:actorIssuer, :actorSubject)
                        """)
                .bind("membershipId", membershipId)
                .bind("tenantId", tenantId)
                .bind("actorIssuer", actor.issuer())
                .bind("actorSubject", actor.subject())
                .fetch().first()
                .switchIfEmpty(Mono.error(new ForbiddenMembershipException()))
                .then();
    }

    private Mono<Void> lockActiveTenant(String tenantId) {
        return databaseClient.sql("SELECT tenant_id FROM tenant WHERE tenant_id = :tenantId AND status = 'ACTIVE' FOR UPDATE")
                .bind("tenantId", tenantId)
                .fetch().first()
                .switchIfEmpty(Mono.error(new ForbiddenMembershipException()))
                .then();
    }

    private Mono<String> identityId(AuthenticatedIdentity identity) {
        return databaseClient.sql("SELECT identity_id FROM user_identity WHERE issuer = :issuer AND subject = :subject")
                .bind("issuer", identity.issuer())
                .bind("subject", identity.subject())
                .map((row, metadata) -> row.get("identity_id", String.class))
                .one()
                .switchIfEmpty(Mono.error(new ForbiddenMembershipException()));
    }

    private Mono<Void> protectFinalOwner(String tenantId, String membershipId, TenantRole role) {
        if (role != TenantRole.TENANT_OWNER) {
            return Mono.empty();
        }
        return databaseClient.sql("""
                        SELECT count(*) AS owners
                        FROM membership_role mr
                        JOIN tenant_membership tm
                          ON tm.membership_id = mr.membership_id AND tm.tenant_id = mr.tenant_id
                        WHERE mr.tenant_id = :tenantId AND mr.role = 'TENANT_OWNER' AND tm.status = 'ACTIVE'
                        """)
                .bind("tenantId", tenantId)
                .map((row, metadata) -> row.get("owners", Long.class))
                .one()
                .flatMap(count -> count == 1
                        ? databaseClient.sql("""
                                        SELECT 1 FROM membership_role
                                        WHERE tenant_id = :tenantId AND membership_id = :membershipId
                                          AND role = 'TENANT_OWNER'
                                        """)
                                .bind("tenantId", tenantId).bind("membershipId", membershipId)
                                .fetch().first()
                                .flatMap(ignored -> Mono.error(new LastTenantOwnerException()))
                                .then()
                        : Mono.empty());
    }

    private Mono<Void> appendAudit(
            String membershipId,
            String tenantId,
            TenantRole role,
            String action,
            AuthenticatedIdentity actor,
            AuthenticatedIdentity approver,
            String requestId) {
        var statement = databaseClient.sql("""
                        INSERT INTO membership_role_audit
                            (event_id, membership_id, tenant_id, role, action,
                             actor_issuer, actor_subject, approved_by_issuer, approved_by_subject, request_id)
                        VALUES (:eventId, :membershipId, :tenantId, :role, :action,
                                :actorIssuer, :actorSubject, :approverIssuer, :approverSubject, :requestId)
                        """)
                .bind("eventId", ulids.next().value())
                .bind("membershipId", membershipId)
                .bind("tenantId", tenantId)
                .bind("role", role.name())
                .bind("action", action)
                .bind("actorIssuer", actor.issuer())
                .bind("actorSubject", actor.subject())
                .bind("requestId", requestId);
        statement = approver == null
                ? statement.bindNull("approverIssuer", String.class).bindNull("approverSubject", String.class)
                : statement.bind("approverIssuer", approver.issuer()).bind("approverSubject", approver.subject());
        return statement.fetch().rowsUpdated().then();
    }
}
