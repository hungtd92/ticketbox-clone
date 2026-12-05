import com.google.protobuf.gradle.*

plugins {
    alias(libs.plugins.openapi.generator)
    alias(libs.plugins.protobuf)
}

val repositoryRoot = rootProject.layout.projectDirectory.dir("..")
val openApiOutput = layout.buildDirectory.dir("generated/openapi")

dependencies {
    api(platform(libs.spring.boot.bom))
    api("org.springframework:spring-web")
    implementation("org.springframework:spring-context")
    api(libs.protobuf.java)
    api(libs.grpc.protobuf)
    api(libs.grpc.stub)
    implementation("com.fasterxml.jackson.core:jackson-annotations")
    implementation("jakarta.annotation:jakarta.annotation-api")
    api("jakarta.validation:jakarta.validation-api")
}

openApiGenerate {
    generatorName.set("spring")
    inputSpec.set(repositoryRoot.file("api/openapi.yaml").asFile.absolutePath)
    outputDir.set(openApiOutput.map { it.asFile.absolutePath })
    apiPackage.set("vn.ticketbox.api")
    modelPackage.set("vn.ticketbox.api.model")
    globalProperties.set(mapOf("apis" to "", "models" to ""))
    configOptions.set(
        mapOf(
            "interfaceOnly" to "true",
            "useTags" to "true",
            "skipDefaultInterface" to "true",
            "useSpringBoot3" to "true",
            "sourceFolder" to ".",
            "openApiNullable" to "false",
            "annotationLibrary" to "none",
            "documentationProvider" to "none",
            "hideGenerationTimestamp" to "true",
        ),
    )
    cleanupOutput.set(true)
}

sourceSets.main {
    java.srcDir(openApiOutput)
    proto.srcDir(repositoryRoot.dir("proto"))
}

tasks.compileJava {
    dependsOn(tasks.openApiGenerate)
}

protobuf {
    protoc {
        artifact = "com.google.protobuf:protoc:${libs.versions.protobuf.get()}"
    }
    plugins {
        id("grpc") {
            artifact = "io.grpc:protoc-gen-grpc-java:${libs.versions.grpc.get()}"
        }
    }
    generateProtoTasks {
        ofSourceSet("main").configureEach {
            plugins {
                id("grpc") {
                    option("@generated=omit")
                }
            }
        }
    }
}

tasks.named("resolveDependencies") {
    doLast {
        configurations.matching { it.name.startsWith("protobufToolsLocator_") }
            .forEach { it.resolve() }
    }
}

tasks.register("generateContracts") {
    dependsOn(tasks.openApiGenerate, "generateProto", ":modules:inventory:generateJooq")
}
