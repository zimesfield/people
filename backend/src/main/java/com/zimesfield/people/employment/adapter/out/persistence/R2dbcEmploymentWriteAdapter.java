package com.zimesfield.people.employment.adapter.out.persistence;

import com.zimesfield.people.employment.application.EmploymentWritePort;
import com.zimesfield.people.employment.domain.Employment;
import com.zimesfield.people.shared.identifier.UlidGenerator;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Mono;

@Repository
public class R2dbcEmploymentWriteAdapter implements EmploymentWritePort {
    private final DatabaseClient database;
    private final TransactionalOperator transactions;
    private final UlidGenerator ids;

    public R2dbcEmploymentWriteAdapter(DatabaseClient database, TransactionalOperator transactions,
                                       UlidGenerator ids) {
        this.database = database;
        this.transactions = transactions;
        this.ids = ids;
    }

    @Override
    public Mono<Boolean> hasActive(String tenantId, String personId) {
        return database.sql("SELECT EXISTS (SELECT 1 FROM employment WHERE tenant_id = :tenantId AND person_id = :personId AND status = 'ACTIVE')")
                .bind("tenantId", tenantId).bind("personId", personId)
                .map((row, metadata) -> Boolean.TRUE.equals(row.get(0, Boolean.class))).one();
    }

    @Override
    public Mono<Employment> create(Employment employment, String actorIssuer, String actorSubject, String requestId) {
        return database.sql("""
                        INSERT INTO employment
                            (employment_id, tenant_id, person_id, organisation_id, start_date, end_date, status,
                             created_by_issuer, created_by_subject)
                        VALUES (:id, :tenantId, :personId, :organisationId, :startDate, NULL, 'ACTIVE',
                                :issuer, :subject)
                        """)
                .bind("id", employment.id().value()).bind("tenantId", employment.tenantId().value())
                .bind("personId", employment.personId().value()).bind("organisationId", employment.organisationId().value())
                .bind("startDate", employment.startDate())
                .bind("issuer", actorIssuer).bind("subject", actorSubject)
                .fetch().rowsUpdated()
                .then(database.sql("""
                                INSERT INTO employment_audit
                                    (event_id, tenant_id, employment_id, action, actor_issuer, actor_subject, request_id)
                                VALUES (:eventId, :tenantId, :employmentId, 'CREATED', :issuer, :subject, :requestId)
                                """)
                        .bind("eventId", ids.next().value()).bind("tenantId", employment.tenantId().value())
                        .bind("employmentId", employment.id().value()).bind("issuer", actorIssuer)
                        .bind("subject", actorSubject).bind("requestId", requestId)
                        .fetch().rowsUpdated())
                .thenReturn(employment)
                .as(transactions::transactional);
    }
}
