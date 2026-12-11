dependencies {
    add("implementation", "io.micrometer:micrometer-core")
    add("implementation", "org.jooq:jooq")
    add("implementation", "org.springframework:spring-tx")
    add("implementation", project(":platform"))
    add("implementation", project(":contracts"))
}

dependencies {
    add("implementation", "org.springframework.boot:spring-boot-starter-data-redis")
    add("implementation", "org.springframework:spring-webmvc")
    add("implementation", "org.springframework.security:spring-security-oauth2-resource-server")
    add("implementation", libs.spring.modulith.core)
}

sourceSets.main {
    resources.srcDir(tasks.register<Copy>("copyRedisScripts") {
        from(rootProject.layout.projectDirectory.dir("../scripts/redis")) {
            include("queue_*.lua")
            into("redis")
        }
        into(layout.buildDirectory.dir("generated/redis-resources"))
    })
}
