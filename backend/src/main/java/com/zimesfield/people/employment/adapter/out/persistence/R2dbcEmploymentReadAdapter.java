package com.zimesfield.people.employment.adapter.out.persistence;

import com.zimesfield.people.employment.application.EmploymentReadPort;
import com.zimesfield.people.employment.domain.Employment;
import com.zimesfield.people.employment.domain.EmploymentStatus;
import com.zimesfield.people.shared.identifier.Ulid;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
public class R2dbcEmploymentReadAdapter implements EmploymentReadPort {
    private static final String SELECT = "SELECT employment_id, tenant_id, person_id, organisation_id, start_date, end_date, status FROM employment ";
    private final DatabaseClient database;

    public R2dbcEmploymentReadAdapter(DatabaseClient database) {
        this.database = database;
    }

    @Override
    public Mono<Employment> findById(String tenantId, String employmentId) {
        return database.sql(SELECT + "WHERE tenant_id = :tenantId AND employment_id = :id")
                .bind("tenantId", tenantId).bind("id", employmentId)
                .map((row, metadata) -> map(row.get("employment_id", String.class), row.get("tenant_id", String.class),
                        row.get("person_id", String.class), row.get("organisation_id", String.class),
                        row.get("start_date", java.time.LocalDate.class), row.get("end_date", java.time.LocalDate.class),
                        row.get("status", String.class))).one();
    }

    @Override
    public Flux<Employment> findAll(String tenantId, long offset, int limit) {
        return database.sql(SELECT + "WHERE tenant_id = :tenantId ORDER BY start_date DESC, employment_id LIMIT :limit OFFSET :offset")
                .bind("tenantId", tenantId).bind("limit", limit).bind("offset", offset)
                .map((row, metadata) -> map(row.get("employment_id", String.class), row.get("tenant_id", String.class),
                        row.get("person_id", String.class), row.get("organisation_id", String.class),
                        row.get("start_date", java.time.LocalDate.class), row.get("end_date", java.time.LocalDate.class),
                        row.get("status", String.class))).all();
    }

    private Employment map(String id, String tenantId, String personId, String organisationId,
                           java.time.LocalDate startDate, java.time.LocalDate endDate, String status) {
        return new Employment(new Ulid(id), new Ulid(tenantId), new Ulid(personId), new Ulid(organisationId),
                startDate, endDate, EmploymentStatus.valueOf(status));
    }
}
