package com.zimesfield.people.organisation.adapter.out.persistence;

import com.zimesfield.people.organisation.application.OrganisationReadPort;
import com.zimesfield.people.organisation.domain.Organisation;
import com.zimesfield.people.organisation.domain.OrganisationStatus;
import com.zimesfield.people.shared.identifier.Ulid;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;

import java.time.OffsetDateTime;

@Repository
public class R2dbcOrganisationReadAdapter implements OrganisationReadPort {

    private final DatabaseClient databaseClient;

    public R2dbcOrganisationReadAdapter(DatabaseClient databaseClient) {
        this.databaseClient = databaseClient;
    }

    @Override
    public Flux<Organisation> findActiveByTenant(Ulid tenantId) {
        return databaseClient.sql("""
                        SELECT organisation_id, tenant_id, business_key, legal_name, display_name,
                               status, created_at, updated_at, created_by, updated_by
                        FROM organisation
                        WHERE tenant_id = :tenantId AND status = 'ACTIVE'
                        ORDER BY business_key
                        """)
                .bind("tenantId", tenantId.value())
                .map((row, metadata) -> new Organisation(
                        new Ulid(row.get("organisation_id", String.class)),
                        new Ulid(row.get("tenant_id", String.class)),
                        row.get("business_key", String.class),
                        row.get("legal_name", String.class),
                        row.get("display_name", String.class),
                        OrganisationStatus.valueOf(row.get("status", String.class)),
                        row.get("created_at", OffsetDateTime.class).toInstant(),
                        row.get("updated_at", OffsetDateTime.class).toInstant(),
                        row.get("created_by", String.class),
                        row.get("updated_by", String.class)))
                .all();
    }
}
