plugins {
    kotlin("jvm")
    alias(libs.plugins.kotlin.spring)
    alias(libs.plugins.ksp)
    alias(libs.plugins.spring.boot)
}

kotlin {
    jvmToolchain(27)
}

dependencies {
    implementation(kotlin("reflect"))
    implementation(project(":spring"))
    implementation(libs.spring.boot.starter.webmvc)
    ksp(project(":compiler"))

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.json.schema)
    testImplementation(libs.spring.boot.starter.webmvc.test)
    testRuntimeOnly(libs.junit.platform.launcher)
}

ksp {
    arg("riss.package", "no.beint.riss.example.generated")
    arg("riss.registry", "ExampleSpec")
    arg("riss.specName", "example")
    arg("riss.scanPackages", "no.beint.riss.example")
    arg("riss.paths", "/api/**")
    arg("riss.strict", "true")
}

tasks.processTestResources {
    from(rootProject.file("agentsapi.schema.json"))
}

tasks.test {
    useJUnitPlatform()
}
