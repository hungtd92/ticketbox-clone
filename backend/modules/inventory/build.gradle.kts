val jooqCodegen by configurations.creating
val migrationDir = layout.projectDirectory.dir("src/main/resources/db/migration/inventory")
val generatedJooq = layout.buildDirectory.dir("generated/jooq")
val jooqConfig = layout.projectDirectory.file("jooq-codegen.xml")

dependencies {
    add("implementation", project(":platform"))
    add("implementation", project(":contracts"))
    add("implementation", "org.springframework.boot:spring-boot-starter-jdbc")
    add("implementation", "org.springframework.boot:spring-boot-starter-data-redis")
    add("implementation", "org.jooq:jooq")
    add("implementation", "org.jobrunr:jobrunr:8.4.1")
    add("implementation", "io.micrometer:micrometer-core")
    add("integrationTestImplementation", "org.jobrunr:jobrunr-spring-boot-3-starter:8.4.1")
    add("integrationTestImplementation", "io.micrometer:micrometer-core")
    add("implementation", libs.spring.modulith.core)
    add("implementation", "com.fasterxml.jackson.core:jackson-databind")
    add("implementation", "org.springframework:spring-webmvc")
    add("implementation", "org.springframework.security:spring-security-oauth2-resource-server")
    add("integrationTestImplementation", project(":contracts"))
    add("integrationTestImplementation", project(":platform"))
    add("integrationTestImplementation", "org.springframework.boot:spring-boot-starter-test")
    add("integrationTestImplementation", "org.springframework.boot:spring-boot-starter-data-redis")
    add("integrationTestImplementation", "org.springframework.boot:spring-boot-starter-jdbc")
    add("integrationTestImplementation", "org.flywaydb:flyway-core")
    add("integrationTestRuntimeOnly", "org.flywaydb:flyway-database-postgresql")
    add("integrationTestRuntimeOnly", "org.postgresql:postgresql")
    add(jooqCodegen.name, platform(libs.spring.boot.bom))
    add(jooqCodegen.name, "org.jooq:jooq-codegen")
    add(jooqCodegen.name, "org.jooq:jooq-meta-extensions:3.19.35")
}

val generateJooq by tasks.registering(JavaExec::class) {
    classpath = jooqCodegen
    javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
    mainClass.set("org.jooq.codegen.GenerationTool")
    workingDir = projectDir
    args(jooqConfig.asFile.absolutePath)
    inputs.file(jooqConfig)
    inputs.dir(migrationDir)
    outputs.dir(generatedJooq)
}

sourceSets.main {
    java.srcDir(generatedJooq)
    resources {
        srcDir(tasks.register<Copy>("copyRedisScripts") {
            from(rootProject.layout.projectDirectory.dir("../scripts/redis")) {
                include("hold.lua", "release.lua", "resize.lua", "reconcile.lua")
                into("redis")
            }
            into(layout.buildDirectory.dir("generated/redis-resources"))
        })
    }
}

tasks.compileJava {
    dependsOn(generateJooq)
}

tasks.named("resolveDependencies") {
    doLast { jooqCodegen.resolve() }
}
