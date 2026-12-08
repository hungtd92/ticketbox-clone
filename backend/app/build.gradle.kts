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
    inputs.file(composeFile)
    systemProperty("ticketbox.compose.file", composeFile.asFile.absolutePath)
}

tasks.register<JavaExec>("seed") {
    description = "Runs the Flyway migrations with the dev profile."
    classpath = sourceSets.main.get().runtimeClasspath
    javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
    mainClass.set("vn.ticketbox.SchemaMigrations")
    args("--spring.profiles.active=dev")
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
    runtimeOnly("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    add("integrationTestImplementation", "org.springframework.boot:spring-boot-starter-test")
    add("integrationTestImplementation", "org.springframework.boot:spring-boot-starter-mail")
}
