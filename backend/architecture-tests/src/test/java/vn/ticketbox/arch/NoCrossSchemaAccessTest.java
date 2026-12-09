package vn.ticketbox.arch;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class NoCrossSchemaAccessTest {
    private static final Pattern INVENTORY_SQL =
            Pattern.compile(
                    "(?i)(?<![\\w.])(?:\"inventory\"|inventory)\\s*\\.\\s*\"?[a-z_]"
                            + "|\\b(?:schema|name)\\s*\\(\\s*\"inventory\"");

    private static final Pattern CHECKIN_SQL =
            Pattern.compile("(?i)\\b(?:from|into|update|join|table)\\s+\"?checkin\"?\\s*\\.");

    @Test
    void generatedTablesAreOnlyUsedByInventory() {
        noClasses()
                .that()
                .resideOutsideOfPackage("vn.ticketbox.inventory..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage("vn.ticketbox.inventory.internal.jooq..")
                .check(ArchitectureClasses.fromProjectArtifacts("backend"));
    }

    @Test
    void inventorySchemaIsOnlyReferencedByInventorySql() throws IOException {
        assertSchemaOwnedBy("inventory", INVENTORY_SQL);
    }

    @Test
    void checkinSchemaIsOnlyReferencedByCheckinSql() throws IOException {
        assertSchemaOwnedBy("checkin", CHECKIN_SQL);
    }

    private static void assertSchemaOwnedBy(String schema, Pattern pattern) throws IOException {
        Path backend = Path.of("..").toAbsolutePath().normalize();
        var violations = new ArrayList<Path>();
        try (var files =
                Files.find(
                        backend,
                        24,
                        (file, attributes) -> {
                            var path = backend.relativize(file).toString();
                            return attributes.isRegularFile()
                                    && path.contains("/src/main/")
                                    && !path.startsWith("modules/" + schema + "/")
                                    && (path.endsWith(".java") || path.endsWith(".sql"));
                        })) {
            for (var file : files.toList()) {
                if (pattern.matcher(Files.readString(file)).find()) {
                    violations.add(backend.relativize(file));
                }
            }
        }
        assertTrue(
                violations.isEmpty(),
                () -> "Cross-schema " + schema + " references: " + violations);
    }
}
