plugins {
    `java-library`
    alias(libs.plugins.spring.boot)
}

configurations.named("integrationTestImplementation") {
    extendsFrom(configurations.implementation.get())
}

tasks.named<Test>("integrationTest") {
    val composeFile = rootProject.layout.projectDirectory.file("../infra/docker-compose.yml")
    val mockPaymentJar = project(":mock-payment").layout.buildDirectory.file("libs/mock-payment.jar")
    dependsOn(":mock-payment:bootJar")
    inputs.file(mockPaymentJar)
    systemProperty("ticketbox.mock-payment.jar", mockPaymentJar.get().asFile.absolutePath)
    val policyFile = rootProject.layout.projectDirectory.file("../deploy/charts/ticketbox-deps/covers-policy.json")
    inputs.file(policyFile)
    systemProperty("ticketbox.covers.policy", policyFile.asFile.absolutePath)
    inputs.file(composeFile)
    systemProperty("ticketbox.compose.file", composeFile.asFile.absolutePath)
}

tasks.named<org.springframework.boot.gradle.tasks.run.BootRun>("bootRun") {
    if (providers.environmentVariable("TICKETBOX_OTEL_ENABLED").orNull == "true") {
        val agent = providers.environmentVariable("TICKETBOX_OTEL_AGENT_PATH")
        jvmArgs("-javaagent:${agent.get()}")
    }
}

tasks.register<JavaExec>("seed") {
    description = "Runs the Flyway migrations with the dev profile."
    classpath = sourceSets.main.get().runtimeClasspath
    javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
    mainClass.set("vn.ticketbox.SchemaMigrations")
    args("--spring.profiles.active=dev")
}

tasks.register<JavaExec>("prepareLoadDatabase") {
    description = "Runs the Flyway migrations and loadtest seeds."
    classpath = sourceSets.main.get().runtimeClasspath
    javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
    mainClass.set("vn.ticketbox.SchemaMigrations")
    args("--spring.profiles.active=loadtest")
}

tasks.register<JavaExec>("mintLoadTokens") {
    description = "Signs local loadtest buyer access tokens."
    classpath = sourceSets.main.get().runtimeClasspath
    javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
    mainClass.set("vn.ticketbox.MintLoadTokens")
    args(
        "--spring.profiles.active=loadtest",
        "--loadtest.tokens-output=${rootProject.layout.projectDirectory.file("../test-results/load/tokens.json").asFile}",
    )
}

dependencies {
    implementation(project(":contracts"))
    implementation(project(":platform"))
    implementation(project(":core"))
    implementation(project(":modules:queue"))
    implementation(project(":modules:inventory"))
    implementation(project(":modules:checkin"))
    implementation(libs.spring.modulith.core)
    implementation("org.springframework.modulith:spring-modulith-events-core:${libs.versions.spring.modulith.get()}")
    runtimeOnly("org.springframework.modulith:spring-modulith-starter-jdbc:${libs.versions.spring.modulith.get()}")
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-data-redis")
    implementation("org.flywaydb:flyway-core")
    implementation("org.jobrunr:jobrunr-spring-boot-3-starter:8.4.1")
    implementation("io.micrometer:micrometer-registry-prometheus")
    runtimeOnly("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    add("integrationTestImplementation", "org.springframework.boot:spring-boot-starter-test")
    add("integrationTestImplementation", "org.springframework.boot:spring-boot-starter-mail")
}
