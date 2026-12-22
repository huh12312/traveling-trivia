plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin { jvmToolchain(21) }

dependencies {
    implementation(project(":core"))
    // Ktor logs through SLF4J; without a binding, server-side errors would vanish.
    runtimeOnly(libs.slf4j.simple)
}

application {
    mainClass.set("io.github.huh12312.travelingtrivia.server.MainKt")
}
