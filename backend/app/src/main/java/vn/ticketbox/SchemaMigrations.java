package vn.ticketbox;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
class SchemaMigrations {
    public static void main(String[] args) {
        new SpringApplicationBuilder(SchemaMigrations.class, DataSourceAutoConfiguration.class)
                .web(WebApplicationType.NONE)
                .run(args)
                .close();
    }

    @Bean
    InitializingBean migrateSchemas(DataSource dataSource, Environment environment) {
        return () -> {
            for (String schema : List.of("app", "queue", "inventory", "checkin")) {
                var locations = new ArrayList<String>();
                locations.add("classpath:db/migration/" + schema);
                String seedLocation = environment.getProperty("ticketbox.seed.locations." + schema);
                if (seedLocation != null) {
                    locations.add(seedLocation);
                }
                var flyway =
                        Flyway.configure()
                                .dataSource(dataSource)
                                .schemas(schema)
                                .locations(locations.toArray(String[]::new))
                                .failOnMissingLocations(true);
                if ("classpath:db/loadtest/inventory".equals(seedLocation)) {
                    int divisor =
                            environment.getRequiredProperty(
                                    "ticketbox.seed.load-capacity-divisor", Integer.class);
                    if (divisor != 1 && divisor != 4) {
                        throw new IllegalArgumentException(
                                "Loadtest inventory divisor must be 1 or 4");
                    }
                    flyway.placeholders(Map.of("loadCapacityDivisor", Integer.toString(divisor)));
                }
                flyway.load().migrate();
            }
        };
    }
}
