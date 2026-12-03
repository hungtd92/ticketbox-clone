package vn.ticketbox.arch;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class NoJpaInHotModulesTest {
    @ParameterizedTest
    @ValueSource(strings = {"queue", "inventory", "checkin"})
    void hotModulesDoNotDependOnJpa(String module) {
        noClasses()
                .should()
                .dependOnClassesThat()
                .resideInAPackage("jakarta.persistence..")
                // The hot modules currently contain migrations only.
                .allowEmptyShould(true)
                .check(ArchitectureClasses.fromProjectArtifacts(module));
    }
}
