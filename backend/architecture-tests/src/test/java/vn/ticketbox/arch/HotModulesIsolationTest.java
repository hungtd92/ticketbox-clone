package vn.ticketbox.arch;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class HotModulesIsolationTest {
    private static final JavaClasses PRODUCTION_CLASSES =
            ArchitectureClasses.fromProjectArtifacts("backend");

    @ParameterizedTest
    @ValueSource(strings = {"queue", "inventory", "checkin"})
    void keepsInternalClassesInsideTheirModule(String module) {
        var moduleClasses = ArchitectureClasses.fromProjectArtifacts(module);
        noClasses()
                .that(
                        describe(
                                "are outside modules/" + module,
                                (JavaClass source) -> !moduleClasses.contain(source.getName())))
                .should()
                .dependOnClassesThat()
                .resideInAPackage("vn.ticketbox." + module + ".internal..")
                .check(PRODUCTION_CLASSES);
    }
}
