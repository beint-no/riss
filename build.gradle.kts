import com.vanniktech.maven.publish.GradlePlugin
import com.vanniktech.maven.publish.JavaLibrary
import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.KotlinJvm
import com.vanniktech.maven.publish.MavenPublishBaseExtension
import com.vanniktech.maven.publish.SourcesJar

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.spring.boot) apply false
    alias(libs.plugins.maven.publish) apply false
}

allprojects {
    group = "no.beint.riss"
    version = "0.10.0"
}

tasks.register("printReleaseVersion") {
    val releaseVersion = version.toString()
    doLast { println(releaseVersion) }
}

subprojects {
    plugins.withId("java") {
        extensions.configure<JavaPluginExtension> {
            toolchain.languageVersion.set(JavaLanguageVersion.of(27))
        }

        tasks.withType<JavaCompile>().configureEach {
            options.release.set(27)
        }
    }

    plugins.withId("com.vanniktech.maven.publish") {
        extensions.configure<MavenPublishBaseExtension>("mavenPublishing") {
            publishToMavenCentral()
            signAllPublications()

            when {
                plugins.hasPlugin("java-gradle-plugin") -> this.configure(
                    GradlePlugin(
                        javadocJar = JavadocJar.Empty(),
                        sourcesJar = SourcesJar.Sources(),
                    ),
                )

                plugins.hasPlugin("org.jetbrains.kotlin.jvm") -> this.configure(
                    KotlinJvm(
                        javadocJar = JavadocJar.Empty(),
                        sourcesJar = SourcesJar.Sources(),
                    ),
                )

                plugins.hasPlugin("java-library") -> this.configure(
                    JavaLibrary(
                        javadocJar = JavadocJar.Empty(),
                        sourcesJar = SourcesJar.Sources(),
                    ),
                )
            }

            pom {
                name.set("Riss ${project.name}")
                description.set(
                    when (project.name) {
                        "model" -> "Shared contract model for AgentsAPI and OpenAPI 3.1."
                        "runtime" -> "Dependency-free Java runtime that serves a compiled Riss spec."
                        "compiler" -> "KSP compiler for AgentsAPI, OpenAPI 3.1 and request validation."
                        "spring" -> "Spring MVC validation and optional OpenAPI endpoints."
                        "gradle-plugin" -> "Gradle integration for Riss catalogs and validators."
                        "mcp" -> "AgentsAPI discovery and dependency-free MCP tools for HTTP APIs."
                        else -> "Compile-time HTTP contracts and validation for Spring MVC."
                    },
                )
                inceptionYear.set("2026")
                url.set("https://github.com/beint-no/riss")
                licenses {
                    license {
                        name.set("Apache-2.0")
                        url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                    }
                }
                developers {
                    developer {
                        id.set("beint-no")
                        name.set("Beint")
                        url.set("https://github.com/beint-no")
                    }
                }
                scm {
                    url.set("https://github.com/beint-no/riss")
                    connection.set("scm:git:https://github.com/beint-no/riss.git")
                    developerConnection.set("scm:git:ssh://git@github.com/beint-no/riss.git")
                }
            }
        }
    }
}
