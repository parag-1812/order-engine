package com.cloudkitchen.order_engine.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.dao.OptimisticLockingFailureException;

import java.time.Duration;

@Configuration
public class RetryConfig {

    /**
     * Retries stock-changing operations that lost an optimistic-lock race
     * (InventoryEntity has a @Version column). Each attempt must run in a NEW
     * transaction, so this template is applied from the controller, outside the
     * @Transactional service method. Only lock conflicts are retried; business
     * errors such as "insufficient inventory" fail immediately.
     */
    @Bean
    public RetryTemplate stockRetryTemplate() {
        RetryPolicy policy = RetryPolicy.builder()
                .includes(OptimisticLockingFailureException.class)
                .maxRetries(3)
                .delay(Duration.ofMillis(25))
                .multiplier(2.0)
                .jitter(Duration.ofMillis(10))
                .maxDelay(Duration.ofMillis(200))
                .build();
        return new RetryTemplate(policy);
    }
}
