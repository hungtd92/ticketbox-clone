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
                                    && !path.startsWith("modules/inventory/")
                                    && (path.endsWith(".java") || path.endsWith(".sql"));
                        })) {
            for (var file : files.toList()) {
                if (INVENTORY_SQL.matcher(Files.readString(file)).find()) {
                    violations.add(backend.relativize(file));
                }
            }
        }
        assertTrue(violations.isEmpty(), () -> "Cross-schema inventory references: " + violations);
    }
}
