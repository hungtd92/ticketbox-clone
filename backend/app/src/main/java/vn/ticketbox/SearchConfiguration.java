package vn.ticketbox;

import javax.sql.DataSource;
import org.jobrunr.jobs.mappers.JobMapper;
import org.jobrunr.storage.StorageProvider;
import org.jobrunr.storage.sql.postgres.PostgresStorageProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import vn.ticketbox.catalog.SearchOrganizerNames;
import vn.ticketbox.organizer.OrganizerService;

@Configuration(proxyBeanMethods = false)
class SearchConfiguration {
    @Bean
    SearchOrganizerNames searchOrganizerNames(
            OrganizerService organizers, PlatformTransactionManager transactions) {
        var outsideCatalog = new TransactionTemplate(transactions);
        outsideCatalog.setPropagationBehavior(TransactionDefinition.PROPAGATION_NOT_SUPPORTED);
        return ids -> outsideCatalog.execute(status -> organizers.names(ids));
    }

    @Bean
    @DependsOn("migrateSchemas")
    StorageProvider jobRunrStorage(DataSource dataSource, JobMapper mapper) {
        var storage = new PostgresStorageProvider(dataSource, "app.");
        storage.setJobMapper(mapper);
        return storage;
    }
}
