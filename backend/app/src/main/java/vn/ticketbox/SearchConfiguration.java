package vn.ticketbox;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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
}
