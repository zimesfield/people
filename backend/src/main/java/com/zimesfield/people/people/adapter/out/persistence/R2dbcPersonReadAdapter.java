package com.zimesfield.people.people.adapter.out.persistence;

import com.zimesfield.people.people.application.PersonReadPort;
import com.zimesfield.people.people.domain.Person;
import com.zimesfield.people.people.domain.PersonStatus;
import com.zimesfield.people.shared.identifier.Ulid;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
public class R2dbcPersonReadAdapter implements PersonReadPort {
    private static final String SELECT = "SELECT person_id, tenant_id, first_name, last_name, work_email, work_phone, status FROM person ";
    private final DatabaseClient database;

    public R2dbcPersonReadAdapter(DatabaseClient database) {
        this.database = database;
    }

    @Override
    public Mono<Person> findById(String tenantId, String personId) {
        return database.sql(SELECT + "WHERE tenant_id = :tenantId AND person_id = :personId")
                .bind("tenantId", tenantId).bind("personId", personId)
                .map((row, metadata) -> map(row.get("person_id", String.class), row.get("tenant_id", String.class),
                        row.get("first_name", String.class), row.get("last_name", String.class),
                        row.get("work_email", String.class), row.get("work_phone", String.class),
                        row.get("status", String.class))).one();
    }

    @Override
    public Flux<Person> findAll(String tenantId, long offset, int limit) {
        return database.sql(SELECT + "WHERE tenant_id = :tenantId ORDER BY last_name, first_name, person_id LIMIT :limit OFFSET :offset")
                .bind("tenantId", tenantId).bind("limit", limit).bind("offset", offset)
                .map((row, metadata) -> map(row.get("person_id", String.class), row.get("tenant_id", String.class),
                        row.get("first_name", String.class), row.get("last_name", String.class),
                        row.get("work_email", String.class), row.get("work_phone", String.class),
                        row.get("status", String.class))).all();
    }

    private Person map(String id, String tenantId, String firstName, String lastName,
                       String email, String phone, String status) {
        return new Person(new Ulid(id), new Ulid(tenantId), firstName, lastName, email, phone,
                PersonStatus.valueOf(status));
    }
}
