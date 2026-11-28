package com.zimesfield.people.tenancy.adapter.out.persistence;

import org.springframework.stereotype.Component;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.function.Supplier;

/** Runs a tenant-owned database unit of work with transaction-local PostgreSQL tenant state. */
@Component
public class TenantTransactionExecutor {

    private final TenantDatabaseSession databaseSession;
    private final TransactionalOperator transactions;

    public TenantTransactionExecutor(
            TenantDatabaseSession databaseSession,
            TransactionalOperator transactions) {
        this.databaseSession = databaseSession;
        this.transactions = transactions;
    }

    public <T> Mono<T> execute(String validatedTenantId, Supplier<Mono<T>> work) {
        return databaseSession.setTenant(validatedTenantId)
                .then(Mono.defer(work))
                .as(transactions::transactional);
    }

    public <T> Flux<T> executeMany(String validatedTenantId, Supplier<Flux<T>> work) {
        return databaseSession.setTenant(validatedTenantId)
                .thenMany(Flux.defer(work))
                .as(transactions::transactional);
    }
}
