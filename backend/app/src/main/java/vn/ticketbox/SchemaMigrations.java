package vn.ticketbox;

import java.util.List;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class SchemaMigrations {
    @Bean
    InitializingBean migrateSchemas(DataSource dataSource) {
        return () -> {
            for (String schema : List.of("app", "queue", "inventory", "checkin")) {
                Flyway.configure()
                        .dataSource(dataSource)
                        .schemas(schema)
                        .locations("classpath:db/migration/" + schema)
                        .failOnMissingLocations(true)
                        .load()
                        .migrate();
            }
        };
    }
}
