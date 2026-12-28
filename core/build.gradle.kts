plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(21)
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    api(libs.kotlinx.serialization.json)
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.cio)
    implementation(libs.ktor.server.websockets)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.websockets)

    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.test {
    useJUnitPlatform()
    // Tests validate every bundled pack, so an edited one must run them again. Those in content/more are not in every edition
    // of the app; see content/SCHEMA.md.
    val folders = listOf("content/packs", "content/more/packs").map { rootProject.file(it) }
    val playList = rootProject.file("content/play-packs.txt")
    inputs.files(folders).withPropertyName("bundledPacks").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(playList).withPropertyName("playPacks").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("packs.dirs", folders.joinToString(File.pathSeparator))
    systemProperty("packs.play", playList.path)
}
