package com.zimesfield.people.people.adapter.out.persistence;

import com.zimesfield.people.people.api.PersonDirectory;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

@Repository
public class R2dbcPersonDirectoryAdapter implements PersonDirectory {
    private final DatabaseClient database;

    public R2dbcPersonDirectoryAdapter(DatabaseClient database) {
        this.database = database;
    }

    @Override
    public Mono<Boolean> existsActive(String tenantId, String personId) {
        return database.sql("""
                        SELECT EXISTS (SELECT 1 FROM person
                                       WHERE tenant_id = :tenantId AND person_id = :personId AND status = 'ACTIVE')
                        """)
                .bind("tenantId", tenantId).bind("personId", personId)
                .map((row, metadata) -> Boolean.TRUE.equals(row.get(0, Boolean.class))).one();
    }
}
