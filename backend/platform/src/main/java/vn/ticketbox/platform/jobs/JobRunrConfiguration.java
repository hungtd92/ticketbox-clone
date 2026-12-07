package vn.ticketbox.platform.jobs;

import javax.sql.DataSource;
import org.jobrunr.jobs.mappers.JobMapper;
import org.jobrunr.storage.StorageProvider;
import org.jobrunr.storage.sql.postgres.PostgresStorageProvider;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
class JobRunrConfiguration {
    @Bean
    @DependsOn("migrateSchemas")
    StorageProvider jobRunrStorage(DataSource dataSource, JobMapper mapper) {
        var storage = new PostgresStorageProvider(dataSource, "app.");
        storage.setJobMapper(mapper);
        return storage;
    }

    @Bean
    static BeanFactoryPostProcessor requireDisabledJobRunrDashboard(Environment environment) {
        // The bundled JobRunr dashboard binds a wildcard address.
        return factory -> {
            if (environment.getProperty("jobrunr.dashboard.enabled", boolean.class, false)) {
                throw new IllegalStateException(
                        "The bundled JobRunr dashboard cannot bind to loopback. Keep it disabled.");
            }
        };
    }
}
