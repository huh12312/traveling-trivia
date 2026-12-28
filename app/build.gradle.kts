import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Release signing comes from keystore.properties (local, git-ignored) or CI environment variables.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signingValue(key: String, env: String): String? =
    keystoreProps.getProperty(key) ?: System.getenv(env)

android {
    namespace = "io.github.huh12312.travelingtrivia"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.huh12312.travelingtrivia"
        minSdk = 26
        targetSdk = 36
        versionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("VERSION_NAME") ?: "0.1.0"
    }

    // Who hands the app out decides what may be in it. What differs is in src/full and src/play; docs/DESIGN.md, "Two editions".
    flavorDimensions += "store"
    productFlavors {
        /** From GitHub: everything. The applicationId and the signing key must never change, or nobody's app can update itself. */
        create("full") {
            dimension = "store"
        }
        /** From Google Play: within its policies. A separate app to Android, but it plays in the same rooms. */
        create("play") {
            dimension = "store"
            applicationId = "org.thebrutus.travelingtrivia"
        }
    }

    signingConfigs {
        val storePath = signingValue("storeFile", "TT_KEYSTORE_FILE")
        if (storePath != null) {
            create("release") {
                storeFile = rootProject.file(storePath)
                storePassword = signingValue("storePassword", "TT_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "TT_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "TT_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }

    // Font licence texts, shown in Settings > About.
    sourceSets["main"].assets.srcDir(rootProject.file("licenses"))

    packaging {
        resources.excludes += setOf(
            "META-INF/INDEX.LIST",
            "META-INF/io.netty.versions.properties",
            "META-INF/{AL2.0,LGPL2.1}",
            "META-INF/DEPENDENCIES",
            "META-INF/LICENSE*",
            "META-INF/NOTICE*",
        )
    }
}

/**
 * Puts question packs into an app as assets/packs/<id>.json, and stops the build unless they are exactly the ones expected.
 * For the play edition that is the list in content/play-packs.txt, so that no other pack can slip into it.
 */
abstract class BundlePacks : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val packs: ConfigurableFileCollection

    /** Ids, one on each line. */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val playList: RegularFileProperty

    /** Whether anything outside [playList] may be bundled. */
    @get:Input
    abstract val onlyPlayList: Property<Boolean>

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun bundle() {
        val listed = playList.get().asFile.readLines().filter { it.isNotBlank() }.toSet()
        val found = packs.files.map { it.name.removeSuffix(".json") }
        val missing = listed - found.toSet()
        val extra = if (onlyPlayList.get()) found - listed else emptyList()
        if (missing.isNotEmpty() || extra.isNotEmpty() || found.size != found.toSet().size) {
            throw GradleException("The packs to bundle do not match content/play-packs.txt. Missing: $missing. Not allowed: $extra.")
        }
        files.sync {
            from(packs)
            into(output.dir("packs"))
        }
    }
}

androidComponents {
    onVariants { variant ->
        val play = variant.flavorName == "play"
        val bundlePacks = tasks.register<BundlePacks>("bundle${variant.name.replaceFirstChar(Char::uppercase)}Packs") {
            packs.from(rootProject.fileTree("content/packs") { include("*.json") })
            if (!play) packs.from(rootProject.fileTree("content/more/packs") { include("*.json") })
            playList = rootProject.file("content/play-packs.txt")
            onlyPlayList = play
        }
        variant.sources.assets?.addGeneratedSourceDirectory(bundlePacks, BundlePacks::output)
    }
}

// Unit tests read these straight from the repository, so a change to them must run the tests again.
tasks.withType<Test>().configureEach {
    inputs.dir(rootProject.file("content")).withPropertyName("content").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(rootProject.file("docs/MAKE_A_THEME.md")).withPropertyName("guide").withPathSensitivity(PathSensitivity.RELATIVE)
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core"))
    // Writing questions with AI.
    "fullImplementation"(project(":llm"))

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.play.services.nearby)
    // Showing the game on a Chromecast.
    implementation(libs.play.services.cast.framework)
    implementation(libs.androidx.mediarouter)
    // Draws the QR code of the invitation. Nothing leaves the device for it.
    implementation(libs.zxing.core)
    // Themes from a link, and in the full edition the app's own updates; the same OkHttp that :core already brings in.
    implementation(libs.okhttp)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.windowsizeclass)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
