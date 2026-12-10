dependencies {
    add("implementation", "io.micrometer:micrometer-core")
    add("implementation", project(":platform"))
    add("implementation", project(":contracts"))
    add("implementation", "org.springframework.boot:spring-boot-starter-jdbc")
    add("implementation", "org.jooq:jooq")
    add("implementation", "org.springframework:spring-web")
    add("implementation", "com.fasterxml.jackson.core:jackson-databind")
    add("implementation", libs.spring.modulith.core)
}
