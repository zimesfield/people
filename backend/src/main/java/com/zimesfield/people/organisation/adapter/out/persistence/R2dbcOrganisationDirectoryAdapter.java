package com.zimesfield.people.organisation.adapter.out.persistence;

import com.zimesfield.people.organisation.api.OrganisationDirectory;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

@Repository
public class R2dbcOrganisationDirectoryAdapter implements OrganisationDirectory {
    private final DatabaseClient database;

    public R2dbcOrganisationDirectoryAdapter(DatabaseClient database) {
        this.database = database;
    }

    @Override
    public Mono<Boolean> existsActive(String tenantId, String organisationId) {
        return database.sql("""
                        SELECT EXISTS (SELECT 1 FROM organisation
                                       WHERE tenant_id = :tenantId
                                         AND organisation_id = :organisationId
                                         AND status = 'ACTIVE')
                        """)
                .bind("tenantId", tenantId).bind("organisationId", organisationId)
                .map((row, metadata) -> Boolean.TRUE.equals(row.get(0, Boolean.class))).one();
    }
}
