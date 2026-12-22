package vn.ticketbox;

import static org.mockito.Mockito.mockStatic;

import org.junit.jupiter.api.Test;

class MigrationModeTest {
    @Test
    void runsOnlySchemaMigrationsAndReturns() {
        try (var migrations = mockStatic(SchemaMigrations.class)) {
            App.main(new String[] {"--migrate-only"});
            migrations.verify(() -> SchemaMigrations.main(new String[0]));
        }
    }
}
