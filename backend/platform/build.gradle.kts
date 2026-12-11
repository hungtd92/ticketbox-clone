dependencies {
    add("implementation", "org.springframework.boot:spring-boot-starter-web")
    add("testImplementation", "org.springframework.boot:spring-boot-starter-test")
    add("testImplementation", libs.mockwebserver)
}

dependencies {
    add("api", project(":contracts"))
    add("api", "org.springframework.boot:spring-boot-starter-oauth2-resource-server")
    add("implementation", libs.spring.modulith.core)
    add("implementation", "io.micrometer:micrometer-core")
    add("implementation", "org.springframework.boot:spring-boot-starter-data-redis")
    add("compileOnly", "org.jobrunr:jobrunr:8.4.1")
}

tasks.processResources {
    from(rootProject.layout.projectDirectory.file("../scripts/redis/ratelimit.lua")) {
        into("redis")
    }
}
