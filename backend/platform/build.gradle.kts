dependencies {
    add("implementation", "org.springframework.boot:spring-boot-starter-web")
    add("testImplementation", "org.springframework.boot:spring-boot-starter-test")
}

dependencies {
    add("api", project(":contracts"))
    add("api", "org.springframework.boot:spring-boot-starter-oauth2-resource-server")
    add("implementation", libs.spring.modulith.core)
    add("implementation", "org.springframework.boot:spring-boot-starter-data-redis")
    add("compileOnly", "org.jobrunr:jobrunr:8.4.1")
}
