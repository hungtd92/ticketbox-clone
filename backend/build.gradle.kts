import com.diffplug.gradle.spotless.SpotlessExtension
import org.gradle.api.plugins.jvm.JvmTestSuite

plugins {
    alias(libs.plugins.spring.boot) apply false
    alias(libs.plugins.spotless) apply false
}

val nettyVersion = libs.versions.netty.get()
val tomcatVersion = libs.versions.tomcat.get()

subprojects {
    // :modules groups the hot cores and has no sources of its own.
    if (path == ":modules") return@subprojects

    apply(plugin = "java-library")
    apply(plugin = "com.diffplug.spotless")

    group = "vn.ticketbox"

    repositories {
        mavenCentral()
    }

    configure<JavaPluginExtension> {
        toolchain.languageVersion.set(JavaLanguageVersion.of(21))
    }

    configure<SpotlessExtension> {
        java {
            target("src/*/java/**/*.java")
            googleJavaFormat().aosp()
        }
    }

    val springBootBom = rootProject.libs.spring.boot.bom
    dependencies {
        // PM-012: override vá CVE — xoá khi nâng Spring Boot 4 (CR-004).
        add("implementation", platform("io.netty:netty-bom:$nettyVersion"))
        constraints {
            for (module in listOf("core", "el", "websocket")) {
                add("implementation", "org.apache.tomcat.embed:tomcat-embed-$module:$tomcatVersion")
            }
        }
        add("implementation", platform(springBootBom))
        add("testImplementation", platform(springBootBom))
    }

    configure<TestingExtension> {
        suites {
            named<JvmTestSuite>("test") {
                useJUnitJupiter()
            }

            register<JvmTestSuite>("integrationTest") {
                useJUnitJupiter()
                dependencies {
                    implementation(project())
                    implementation(platform(springBootBom))
                    implementation("org.testcontainers:junit-jupiter")
                    implementation("org.testcontainers:postgresql")
                }
                targets.all {
                    testTask.configure {
                        include("**/*IT.class")
                        shouldRunAfter(tasks.named("test"))
                    }
                }
            }
        }
    }

    tasks.register("resolveDependencies") {
        description = "Downloads dependencies for main, unit test, and integration test classpaths."
        val classpaths = listOf(
            "compileClasspath",
            "runtimeClasspath",
            "testCompileClasspath",
            "testRuntimeClasspath",
            "integrationTestCompileClasspath",
            "integrationTestRuntimeClasspath",
        ).map(configurations::named)

        doLast {
            classpaths.forEach { it.get().resolve() }
        }
    }
}
