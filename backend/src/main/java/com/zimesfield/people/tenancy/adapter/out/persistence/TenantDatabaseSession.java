package com.zimesfield.people.tenancy.adapter.out.persistence;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/** Sets transaction-local tenant state. Call only inside TenantTransactionExecutor's transaction. */
@Component
public class TenantDatabaseSession {

    private final DatabaseClient databaseClient;

    public TenantDatabaseSession(DatabaseClient databaseClient) {
        this.databaseClient = databaseClient;
    }

    public Mono<Void> setTenant(String tenantId) {
        return databaseClient.sql("SELECT set_config('app.tenant_id', :tenantId, true)")
                .bind("tenantId", tenantId)
                .map((row, metadata) -> row.get(0, String.class))
                .first()
                .then();
    }
}
