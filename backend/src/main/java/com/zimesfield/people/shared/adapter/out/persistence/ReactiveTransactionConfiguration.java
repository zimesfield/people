package com.zimesfield.people.shared.adapter.out.persistence;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import com.zimesfield.people.shared.identifier.UlidGenerator;

@Configuration
public class ReactiveTransactionConfiguration {

    @Bean
    @ConditionalOnMissingBean
    UlidGenerator ulidGenerator() {
        return new UlidGenerator();
    }

    @Bean
    @ConditionalOnMissingBean(TransactionalOperator.class)
    TransactionalOperator transactionalOperator(ReactiveTransactionManager transactionManager) {
        return TransactionalOperator.create(transactionManager);
    }
}
