pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // The voice pack's runtime and model, straight from their projects' GitHub releases. :voicepack pins a
        // SHA-256 for each file and checks it before use. Gradle's cache keeps them; nothing else is looked for here.
        fun gitHubReleases(group: String, pattern: String) = exclusiveContent {
            forRepository {
                ivy("https://github.com") {
                    patternLayout { artifact(pattern) }
                    metadataSources { artifact() }
                }
            }
            filter { includeGroup(group) }
        }
        gitHubReleases("sherpa-onnx.release", "k2-fsa/sherpa-onnx/releases/download/v[revision]/[module]-[revision].[ext]")
        gitHubReleases("sherpa-onnx.tts-models", "k2-fsa/sherpa-onnx/releases/download/tts-models/[module]-v[revision].[ext]")
        gitHubReleases("piper-phonemize.release", "csukuangfj/piper-phonemize/releases/download/v[revision]/[module]-[revision].[ext]")
    }
}
rootProject.name = "TravelingTrivia"
include(":core", ":llm", ":server", ":app", ":voicepack")
