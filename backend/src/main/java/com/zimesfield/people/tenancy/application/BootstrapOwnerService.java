package com.zimesfield.people.tenancy.application;

import com.zimesfield.people.identity.api.AuthenticatedIdentity;
import com.zimesfield.people.shared.identifier.UlidGenerator;
import com.zimesfield.people.tenancy.domain.bootstrap.BootstrapApproval;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

/** No public adapter exists. The service is absent unless bootstrap operations are explicitly activated. */
@Service
@ConditionalOnProperty(prefix = "zimesfield.bootstrap", name = "operational-enabled", havingValue = "true")
@Profile("!prod")
public class BootstrapOwnerService {

    private static final Duration INVITATION_LIFETIME = Duration.ofMinutes(20);
    private final DatabaseClient databaseClient;
    private final TransactionalOperator transactions;
    private final BootstrapOperatorAuthorizer operatorAuthorizer;
    private final UlidGenerator ulids;
    private final SecureRandom secureRandom = new SecureRandom();

    public BootstrapOwnerService(
            DatabaseClient databaseClient,
            TransactionalOperator transactions,
            BootstrapOperatorAuthorizer operatorAuthorizer,
            UlidGenerator ulids) {
        this.databaseClient = databaseClient;
        this.transactions = transactions;
        this.operatorAuthorizer = operatorAuthorizer;
        this.ulids = ulids;
    }

    public Mono<BootstrapInvitation> requestFirstOwner(String tenantName, BootstrapApproval approval) {
        if (tenantName == null || tenantName.isBlank() || tenantName.length() > 200) {
            return Mono.error(new IllegalArgumentException("Tenant name must contain 1 to 200 characters"));
        }
        byte[] tokenBytes = new byte[32];
        secureRandom.nextBytes(tokenBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        byte[] tokenHash = sha256(token);
        String tenantId = ulids.next().value();
        String invitationId = ulids.next().value();
        Instant expiresAt = Instant.now().plus(INVITATION_LIFETIME);

        Mono<Void> persist = databaseClient.sql("""
                        INSERT INTO tenant (tenant_id, name, status)
                        VALUES (:tenantId, :tenantName, 'PENDING_OWNER')
                        """)
                .bind("tenantId", tenantId)
                .bind("tenantName", tenantName)
                .fetch().rowsUpdated().then()
                .then(databaseClient.sql("""
                                INSERT INTO tenant_owner_invitation
                                    (invitation_id, tenant_id, intended_issuer, intended_subject, token_hash,
                                     status, expires_at, requested_by_issuer, requested_by_subject,
                                     approved_by_issuer, approved_by_subject, request_reference)
                                VALUES (:invitationId, :tenantId, :ownerIssuer, :ownerSubject, :tokenHash,
                                        'PENDING', :expiresAt, :requesterIssuer, :requesterSubject,
                                        :approverIssuer, :approverSubject, :requestReference)
                                """)
                        .bind("invitationId", invitationId)
                        .bind("tenantId", tenantId)
                        .bind("ownerIssuer", approval.intendedOwner().issuer())
                        .bind("ownerSubject", approval.intendedOwner().subject())
                        .bind("tokenHash", tokenHash)
                        .bind("expiresAt", expiresAt)
                        .bind("requesterIssuer", approval.requestedBy().issuer())
                        .bind("requesterSubject", approval.requestedBy().subject())
                        .bind("approverIssuer", approval.approvedBy().issuer())
                        .bind("approverSubject", approval.approvedBy().subject())
                        .bind("requestReference", approval.requestReference())
                        .fetch().rowsUpdated().then())
                .then(writeBootstrapAudit(tenantId, invitationId, "REQUESTED", approval.requestedBy(), approval))
                .then(writeBootstrapAudit(tenantId, invitationId, "APPROVED", approval.approvedBy(), approval))
                .then(writeBootstrapAudit(tenantId, invitationId, "INVITED", approval.requestedBy(), approval));

        return operatorAuthorizer.authorizeRequest(approval.requestedBy(), approval.requestReference())
                .then(operatorAuthorizer.authorizeApproval(approval.approvedBy(), approval.requestReference()))
                .then(transactions.transactional(persist))
                .thenReturn(new BootstrapInvitation(tenantId, invitationId, token, expiresAt));
    }

    public Mono<String> redeem(String oneTimeToken, AuthenticatedIdentity authenticatedOwner) {
        if (oneTimeToken == null || oneTimeToken.length() != 43) {
            return Mono.error(new ForbiddenMembershipException());
        }
        byte[] tokenHash = sha256(oneTimeToken);
        return transactions.transactional(databaseClient.sql("""
                        UPDATE tenant_owner_invitation
                        SET status = 'REDEEMED', redeemed_at = statement_timestamp()
                        WHERE token_hash = :tokenHash
                          AND status = 'PENDING'
                          AND expires_at > statement_timestamp()
                          AND intended_issuer = :issuer
                          AND intended_subject = :subject
                        RETURNING tenant_id, invitation_id, request_reference, approved_by_issuer, approved_by_subject
                        """)
                .bind("tokenHash", tokenHash)
                .bind("issuer", authenticatedOwner.issuer())
                .bind("subject", authenticatedOwner.subject())
                .map((row, metadata) -> new RedeemedInvitation(
                        row.get("tenant_id", String.class),
                        row.get("invitation_id", String.class),
                        row.get("request_reference", String.class),
                        row.get("approved_by_issuer", String.class),
                        row.get("approved_by_subject", String.class)))
                .one()
                .switchIfEmpty(Mono.error(new ForbiddenMembershipException()))
                .flatMap(invitation -> createOwnerMembership(invitation, authenticatedOwner))
                .thenReturn("redeemed"));
    }

    private Mono<Void> createOwnerMembership(RedeemedInvitation invitation, AuthenticatedIdentity owner) {
        String identityId = ulids.next().value();
        String membershipId = ulids.next().value();
        String membershipRoleEventId = ulids.next().value();
        String bootstrapEventId = ulids.next().value();

        return databaseClient.sql("""
                        INSERT INTO user_identity (identity_id, issuer, subject)
                        VALUES (:identityId, :issuer, :subject)
                        ON CONFLICT (issuer, subject) DO UPDATE SET issuer = EXCLUDED.issuer
                        RETURNING identity_id
                        """)
                .bind("identityId", identityId)
                .bind("issuer", owner.issuer())
                .bind("subject", owner.subject())
                .map((row, metadata) -> row.get("identity_id", String.class))
                .one()
                .flatMap(actualIdentityId -> databaseClient.sql("""
                                INSERT INTO tenant_membership (membership_id, tenant_id, identity_id, created_by)
                                VALUES (:membershipId, :tenantId, :identityId, :identityId)
                                """)
                        .bind("membershipId", membershipId)
                        .bind("tenantId", invitation.tenantId())
                        .bind("identityId", actualIdentityId)
                        .fetch().rowsUpdated().then())
                .then(databaseClient.sql("""
                                INSERT INTO membership_role (membership_id, tenant_id, role, created_by)
                                VALUES (:membershipId, :tenantId, 'TENANT_OWNER', :identityId)
                                """)
                        .bind("membershipId", membershipId)
                        .bind("tenantId", invitation.tenantId())
                        .bind("identityId", identityId)
                        .fetch().rowsUpdated().then())
                .then(databaseClient.sql("""
                                UPDATE tenant SET status = 'ACTIVE', updated_by = :identityId
                                WHERE tenant_id = :tenantId AND status = 'PENDING_OWNER'
                                """)
                        .bind("identityId", identityId)
                        .bind("tenantId", invitation.tenantId())
                        .fetch().rowsUpdated().then())
                .then(databaseClient.sql("""
                                INSERT INTO membership_role_audit
                                    (event_id, membership_id, tenant_id, role, action,
                                     actor_issuer, actor_subject, approved_by_issuer, approved_by_subject, request_id)
                                VALUES (:eventId, :membershipId, :tenantId, 'TENANT_OWNER', 'GRANTED',
                                        :actorIssuer, :actorSubject, :approverIssuer, :approverSubject, :requestId)
                                """)
                        .bind("eventId", membershipRoleEventId)
                        .bind("membershipId", membershipId)
                        .bind("tenantId", invitation.tenantId())
                        .bind("actorIssuer", owner.issuer())
                        .bind("actorSubject", owner.subject())
                        .bind("approverIssuer", invitation.approverIssuer())
                        .bind("approverSubject", invitation.approverSubject())
                        .bind("requestId", invitation.requestReference())
                        .fetch().rowsUpdated().then())
                .then(databaseClient.sql("""
                                INSERT INTO tenant_bootstrap_audit
                                    (event_id, tenant_id, invitation_id, action, actor_issuer, actor_subject,
                                     intended_issuer, intended_subject, request_reference, request_id)
                                VALUES (:eventId, :tenantId, :invitationId, 'REDEEMED', :actorIssuer, :actorSubject,
                                        :ownerIssuer, :ownerSubject, :requestReference, :requestId)
                                """)
                        .bind("eventId", bootstrapEventId)
                        .bind("tenantId", invitation.tenantId())
                        .bind("invitationId", invitation.invitationId())
                        .bind("actorIssuer", owner.issuer())
                        .bind("actorSubject", owner.subject())
                        .bind("ownerIssuer", owner.issuer())
                        .bind("ownerSubject", owner.subject())
                        .bind("requestReference", invitation.requestReference())
                        .bind("requestId", invitation.requestReference())
                        .fetch().rowsUpdated().then());
    }

    private Mono<Void> writeBootstrapAudit(
            String tenantId,
            String invitationId,
            String action,
            AuthenticatedIdentity actor,
            BootstrapApproval approval) {
        return databaseClient.sql("""
                        INSERT INTO tenant_bootstrap_audit
                            (event_id, tenant_id, invitation_id, action, actor_issuer, actor_subject,
                             intended_issuer, intended_subject, request_reference, request_id)
                        VALUES (:eventId, :tenantId, :invitationId, :action, :actorIssuer, :actorSubject,
                                :ownerIssuer, :ownerSubject, :requestReference, :requestId)
                        """)
                .bind("eventId", ulids.next().value())
                .bind("tenantId", tenantId)
                .bind("invitationId", invitationId)
                .bind("action", action)
                .bind("actorIssuer", actor.issuer())
                .bind("actorSubject", actor.subject())
                .bind("ownerIssuer", approval.intendedOwner().issuer())
                .bind("ownerSubject", approval.intendedOwner().subject())
                .bind("requestReference", approval.requestReference())
                .bind("requestId", approval.requestReference())
                .fetch().rowsUpdated().then();
    }

    private byte[] sha256(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private record RedeemedInvitation(
            String tenantId,
            String invitationId,
            String requestReference,
            String approverIssuer,
            String approverSubject) {
    }
}
