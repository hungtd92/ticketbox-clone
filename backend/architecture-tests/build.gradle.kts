import org.gradle.api.artifacts.component.ProjectComponentIdentifier

dependencies {
    add("testImplementation", project(":app"))
    add("testImplementation", project(":mock-payment"))
    add("testImplementation", project(":contracts"))
    add("testImplementation", libs.spring.modulith.core)
    add("testImplementation", "com.tngtech.archunit:archunit:1.4.2")
}

val runtimeClasspath = configurations.named("testRuntimeClasspath")
val backendArtifacts = runtimeClasspath.get().incoming.artifactView {
    componentFilter { it is ProjectComponentIdentifier }
}.artifacts

tasks.named<Test>("test") {
    doFirst {
        val artifacts = backendArtifacts.artifacts
        systemProperty("architecture.backend", backendArtifacts.artifactFiles.asPath)
        for (module in listOf("queue", "inventory", "checkin")) {
            val artifact = artifacts.single {
                val component = it.id.componentIdentifier as ProjectComponentIdentifier
                component.projectPath == ":modules:$module"
            }
            systemProperty("architecture.$module", artifact.file.absolutePath)
        }
    }
}
