package vn.ticketbox;

import org.springframework.boot.autoconfigure.transaction.TransactionManagerCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
class JdbcTransactionConfiguration {
    @Bean
    TransactionManagerCustomizer<DataSourceTransactionManager> jdbcTransactionSynchronization() {
        // An empty NOT_SUPPORTED or NEVER scope must not retain autocommit connections.
        return manager ->
                manager.setTransactionSynchronization(
                        AbstractPlatformTransactionManager.SYNCHRONIZATION_ON_ACTUAL_TRANSACTION);
    }
}
