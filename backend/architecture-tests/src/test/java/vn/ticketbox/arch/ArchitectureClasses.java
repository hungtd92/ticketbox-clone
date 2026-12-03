package vn.ticketbox.arch;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.Location;
import java.io.File;
import java.net.URI;
import java.nio.file.Path;
import java.util.Arrays;

final class ArchitectureClasses {
    private ArchitectureClasses() {}

    static JavaClasses fromProjectArtifacts(String scope) {
        var locations =
                Arrays.stream(System.getProperty("architecture." + scope).split(File.pathSeparator))
                        .map(Path::of)
                        .map(ArchitectureClasses::artifactLocation)
                        .toList();
        return new ClassFileImporter().importLocations(locations);
    }

    private static Location artifactLocation(Path artifact) {
        URI uri = artifact.toUri();
        if (artifact.toString().endsWith(".jar")) {
            uri = URI.create("jar:" + uri + "!/");
        }
        return Location.of(uri);
    }
}
