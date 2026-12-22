plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin { jvmToolchain(21) }

dependencies {
    implementation(project(":core"))
}

application {
    mainClass.set("io.github.huh12312.travelingtrivia.server.MainKt")
}
