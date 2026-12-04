plugins {
    `java-library`
    alias(libs.plugins.spring.boot)
}

configurations.named("integrationTestImplementation") {
    extendsFrom(configurations.implementation.get())
}

dependencies {
    implementation(project(":contracts"))
    implementation(project(":platform"))
    implementation(project(":core"))
    implementation(project(":modules:queue"))
    implementation(project(":modules:inventory"))
    implementation(project(":modules:checkin"))
    implementation(libs.spring.modulith.core)
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-data-redis")
    implementation("org.flywaydb:flyway-core")
    runtimeOnly("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    add("integrationTestImplementation", "org.springframework.boot:spring-boot-starter-test")
}
