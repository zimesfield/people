package com.zimesfield.people.people.adapter.out.persistence;

import com.zimesfield.people.people.application.PersonWritePort;
import com.zimesfield.people.people.domain.Person;
import com.zimesfield.people.shared.identifier.UlidGenerator;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.r2dbc.core.Parameter;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Mono;

@Repository
public class R2dbcPersonWriteAdapter implements PersonWritePort {
    private final DatabaseClient database;
    private final TransactionalOperator transactions;
    private final UlidGenerator ids;

    public R2dbcPersonWriteAdapter(DatabaseClient database, TransactionalOperator transactions, UlidGenerator ids) {
        this.database = database;
        this.transactions = transactions;
        this.ids = ids;
    }

    @Override
    public Mono<Person> create(Person person, String actorIssuer, String actorSubject, String requestId) {
        return database.sql("""
                        INSERT INTO person (person_id, tenant_id, first_name, last_name, work_email, work_phone,
                                            status, created_by_issuer, created_by_subject)
                        VALUES (:id, :tenantId, :firstName, :lastName, :email, :phone, 'ACTIVE', :issuer, :subject)
                        """)
                .bind("id", person.id().value()).bind("tenantId", person.tenantId().value())
                .bind("firstName", person.firstName()).bind("lastName", person.lastName())
                .bind("email", person.workEmail() == null ? Parameter.empty(String.class) : Parameter.from(person.workEmail()))
                .bind("phone", person.workPhone() == null ? Parameter.empty(String.class) : Parameter.from(person.workPhone()))
                .bind("issuer", actorIssuer).bind("subject", actorSubject)
                .fetch().rowsUpdated()
                .then(database.sql("""
                                INSERT INTO person_audit
                                    (event_id, tenant_id, person_id, action, actor_issuer, actor_subject, request_id)
                                VALUES (:eventId, :tenantId, :personId, 'CREATED', :issuer, :subject, :requestId)
                                """)
                        .bind("eventId", ids.next().value()).bind("tenantId", person.tenantId().value())
                        .bind("personId", person.id().value()).bind("issuer", actorIssuer)
                        .bind("subject", actorSubject).bind("requestId", requestId)
                        .fetch().rowsUpdated())
                .thenReturn(person)
                .as(transactions::transactional);
    }
}
