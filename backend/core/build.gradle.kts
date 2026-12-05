dependencies {
    add("implementation", project(":platform"))
    add("implementation", "software.amazon.awssdk:s3:2.31.78")
    add("implementation", libs.spring.modulith.core)
    add("testImplementation", "org.springframework.boot:spring-boot-starter-test")
    add("implementation", "org.springframework.boot:spring-boot-starter-data-redis")
    add("implementation", "org.springframework.boot:spring-boot-starter-jdbc")
    add("implementation", "org.springframework.boot:spring-boot-starter-mail")
    add("implementation", "org.springframework.boot:spring-boot-starter-validation")
    add("implementation", project(":modules:queue"))
    add("implementation", project(":modules:inventory"))
    add("implementation", project(":modules:checkin"))
}
