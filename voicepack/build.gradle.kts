import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.lang.Float as JavaFloat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.ZipFile
import javax.inject.Inject

// The voice pack: a program of its own, under GPL-3.0 (see LICENSE and docs/VOICE.md). It must not depend on :app,
// :core or anything else of the main app, nor the main app on it.
plugins {
    alias(libs.plugins.android.application)
}

// Release signing: the same key as :app, from keystore.properties (local, git-ignored) or CI environment variables.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signingValue(key: String, env: String): String? = keystoreProps.getProperty(key) ?: System.getenv(env)

// ---- What the voice is made of. To change a version, see "Bumping versions" in docs/VOICE.md. ----

/** A file from a project's GitHub release: where Gradle finds it (repositories in settings.gradle.kts), and its SHA-256. */
class Part(val coordinates: String, val sha256: String)

val runtimePart = Part(
    "sherpa-onnx.release:sherpa-onnx-static-link-onnxruntime:2.0.4@aar",
    "0a8a733aeec4da28f0a22375606ee1c7d8b9c7125babd707a9a0d4e3a3975087",
)
val phonemizerPart = Part(
    "piper-phonemize.release:piper-phonemize:1.6.1@aar",
    "e8cf1b31c85a199f3258144bc5c4c23b1ce942c3e5ed7fea7dd0d4227980e285",
)
val modelPart = Part(
    "sherpa-onnx.tts-models:kokoro-multi-lang:1_0@tar.bz2",
    "60703707bc05ccd48d60e1eb723f38b07d6e474795a0b6a588d7220400e0f7a4",
)

/** Where the source is. Each release has a tag and a page of its own there, voice-v1.2.3. */
val repository = "https://github.com/huh12312/traveling-trivia"

/** Which of the model's 54 voices to ship, by number. KokoroVoices.kt has their names. The rest is blanked out, to save 22 MB. */
val shippedSpeakers = listOf(2, 3, 14, 16, 21, 22, 25, 26)

/** All that espeak-ng needs for American and British English. */
val englishEspeakFiles = listOf(
    "phondata", "phondata-manifest", "phonindex", "phontab", "intonations", "en_dict",
    "lang/gmw/en", "lang/gmw/en-US", "lang/gmw/en-GB-x-rp",
)

android {
    namespace = "io.github.huh12312.travelingtrivia.voicepack"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.huh12312.travelingtrivia.voice"
        minSdk = 26
        targetSdk = 36
        versionCode = (System.getenv("VOICE_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("VOICE_VERSION_NAME") ?: "0.1.0"
        buildConfigField("String", "RUNTIME", "\"${runtimePart.coordinates.version()}\"")
        buildConfigField("String", "PHONEMIZER", "\"${phonemizerPart.coordinates.version()}\"")
    }

    // The same program for two stores. Everything they do not share is here, in src/play and behind BuildConfig.STANDALONE.
    flavorDimensions += "store"
    productFlavors {
        // On GitHub, installed by the trivia app: an engine without a launcher icon.
        create("full") {
            dimension = "store"
            buildConfigField("boolean", "STANDALONE", "false")
            buildConfigField("String", "SOURCE_URL", "\"$repository/tree/main/voicepack\"")
        }
        // On Google Play, where it has to make sense on its own: with a launcher icon and a screen that explains itself.
        create("play") {
            dimension = "store"
            applicationId = "org.thebrutus.travelingtrivia.voice"
            buildConfigField("boolean", "STANDALONE", "true")
            buildConfigField("String", "SOURCE_URL", "\"$repository/releases/tag/voice-v${defaultConfig.versionName}\"")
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
        debug {
            // x86_64 is for the emulator.
            ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
            ndk { abiFilters += "arm64-v8a" }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { buildConfig = true }

    lint { disable += "ChromeOsAbiSupport" } // Release builds are for phones and tablets.

    // The weights hardly compress, and uncompressed they are mapped into memory instead of unpacked into it. This goes
    // for the bundle too: it makes Play leave them alone.
    androidResources { noCompress += "onnx" }
}

fun String.version() = substringAfterLast(':').substringBefore('@')

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

// ---- Fetching, checking and unpacking ----

fun fetched(name: String, part: Part): FileCollection {
    val bucket = configurations.create(name) {
        isCanBeConsumed = false
        isTransitive = false
    }
    dependencies.add(name, part.coordinates)
    return bucket
}

/** Nothing is taken out of a downloaded file before this has passed. */
abstract class CheckedPart : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val part: ConfigurableFileCollection

    @get:Input
    abstract val sha256: Property<String>

    protected fun checked(): File {
        val file = part.singleFile
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (actual != sha256.get()) {
            throw GradleException("${file.name} is not the file this build expects.\n  expected SHA-256 ${sha256.get()}\n  got              $actual\nSee \"Bumping versions\" in docs/VOICE.md.")
        }
        return file
    }
}

/** The classes and native libraries of an AAR. */
@DisableCachingByDefault(because = "Only unpacks a file that is already cached")
abstract class UnpackAar : CheckedPart() {
    @get:OutputFile
    abstract val classes: RegularFileProperty

    @get:OutputDirectory
    abstract val libraries: DirectoryProperty

    @TaskAction
    fun unpack() {
        val libs = libraries.get().asFile.apply { deleteRecursively(); mkdirs() }
        ZipFile(checked()).use { zip ->
            for (entry in zip.entries()) {
                val to = when {
                    entry.name == "classes.jar" -> classes.get().asFile
                    Regex("jni/(arm64-v8a|x86_64)/[\\w-]+\\.so").matches(entry.name) -> File(libs, entry.name.removePrefix("jni/"))
                    else -> continue
                }
                to.parentFile.mkdirs()
                zip.getInputStream(entry).use { input -> to.outputStream().use(input::copyTo) }
            }
        }
    }
}

/**
 * Kokoro's files as the app reads them: the weights as 16-bit floats (see [HalfPrecision]), the voices that are wanted,
 * the token table, and espeak-ng's English data out of the model's archive.
 */
@DisableCachingByDefault(because = "Large, and quick to make from a file that is already cached")
abstract class PrepareModel : CheckedPart() {
    @get:Input
    abstract val speakers: ListProperty<Int>

    @get:Input
    abstract val espeakFiles: ListProperty<String>

    @get:OutputDirectory
    abstract val assets: DirectoryProperty

    @get:Inject
    abstract val archives: ArchiveOperations

    @TaskAction
    fun prepare() {
        val archive = checked()
        val out = assets.get().asFile.apply { deleteRecursively(); mkdirs() }
        val kokoro = File(out, "kokoro").apply { mkdirs() }
        val wanted = espeakFiles.get().toMutableSet()
        val missing = mutableSetOf("model.onnx", "voices.bin", "tokens.txt")
        archives.tarTree(archives.bzip2(archive)).visit {
            if (isDirectory) return@visit
            val name = relativePath.segments.drop(1).joinToString("/")
            val espeak = name.removePrefix("espeak-ng-data/")
            when {
                name == "model.onnx" -> HalfPrecision.convert(file, File(kokoro, name))
                name == "voices.bin" -> File(kokoro, name).writeBytes(keepSpeakers(file.readBytes()))
                name == "tokens.txt" -> copyTo(File(kokoro, name))
                espeak != name && wanted.remove(espeak) -> copyTo(File(out, name).apply { parentFile.mkdirs() })
            }
            missing -= name
        }
        if (missing.isNotEmpty() || wanted.isNotEmpty()) throw GradleException("Not in ${archive.name}: $missing $wanted")
    }

    /** The runtime insists on the full size, so the others become zeros, which compress to nothing. */
    private fun keepSpeakers(all: ByteArray): ByteArray {
        if (all.size != SPEAKERS * STYLE_BYTES) throw GradleException("voices.bin has an unexpected size: ${all.size}")
        val kept = ByteArray(all.size)
        speakers.get().forEach { all.copyInto(kept, it * STYLE_BYTES, it * STYLE_BYTES, (it + 1) * STYLE_BYTES) }
        return kept
    }

    private companion object {
        const val SPEAKERS = 54

        /** 510 lengths of text, 256 floats each. */
        const val STYLE_BYTES = 510 * 256 * 4
    }
}

/**
 * Halves an ONNX model: large 32-bit float weights are stored as 16-bit ones, each followed by a Cast back to 32 bits,
 * which the runtime carries out once, while loading. It computes with 32 bits as before. The int8 version of Kokoro
 * would be smaller still, but takes more than twice as long to speak.
 *
 * ONNX files are Protocol Buffers; the few fields that matter are read and written by hand here, to keep the build free of
 * further dependencies. Numbers are field numbers from onnx.proto.
 */
object HalfPrecision {
    private const val FLOAT = 1L
    private const val FLOAT16 = 10L
    private const val SMALLEST = 1024 * 4

    private class Field(val number: Int, val start: Int, val body: Int, val end: Int)
    private class Weights(val field: Field, val name: String, val dims: List<Long>, val raw: Field)

    fun convert(from: File, to: File) {
        RandomAccessFile(from, "r").use { file ->
            val model = file.channel.map(FileChannel.MapMode.READ_ONLY, 0, file.length()).order(ByteOrder.LITTLE_ENDIAN)
            val graph = fields(model, 0, model.limit()).single { it.number == 7 }
            val inGraph = fields(model, graph.body, graph.end)
            val weights = inGraph.filter { it.number == 5 }.mapNotNull { weights(model, it) }.associateBy { it.field }
            if (weights.size < 100) throw GradleException("Only ${weights.size} weights to convert: has the model changed?")

            val casts = weights.values.map { message(1, cast(it.name)) }
            val headers = weights.mapValues { (_, w) -> header(w) }
            val graphSize = casts.sumOf { it.size.toLong() } + inGraph.sumOf { f ->
                weights[f]?.let { w -> headers.getValue(f).size.toLong() + (w.raw.end - w.raw.body) / 2 } ?: (f.end - f.start).toLong()
            }
            to.outputStream().buffered(1 shl 20).use { out ->
                out.copy(model, 0, graph.start)
                out.write(tag(7) + varint(graphSize))
                casts.forEach(out::write)
                for (f in inGraph) {
                    val w = weights[f]
                    if (w == null) {
                        out.copy(model, f.start, f.end)
                    } else {
                        out.write(headers.getValue(f))
                        for (at in w.raw.body until w.raw.end step 4) {
                            val half = JavaFloat.floatToFloat16(model.getFloat(at)).toInt()
                            out.write(half)
                            out.write(half shr 8)
                        }
                    }
                }
                out.copy(model, graph.end, model.limit())
            }
        }
    }

    /** A TensorProto worth converting, or null. */
    private fun weights(model: ByteBuffer, field: Field): Weights? {
        var type = 0L
        var name = ""
        val dims = mutableListOf<Long>()
        var raw: Field? = null
        for (f in fields(model, field.body, field.end)) when (f.number) {
            1 -> {
                // Packed or one by one.
                val at = model.duplicate().order(ByteOrder.LITTLE_ENDIAN)
                at.position(f.body)
                while (at.position() < f.end) dims += readVarint(at)
            }
            2 -> type = readVarint(model.duplicate().position(f.body) as ByteBuffer)
            8 -> name = ByteArray(f.end - f.body).also { model.duplicate().position(f.body).get(it) }.toString(Charsets.UTF_8)
            9 -> raw = f
        }
        val data = raw ?: return null
        if (type != FLOAT || data.end - data.body < SMALLEST) return null
        for (at in data.body until data.end step 4) {
            val x = model.getFloat(at)
            if (!(x > -65_504f && x < 65_504f)) return null
        }
        return Weights(field, name, dims, data)
    }

    /** Everything of the new TensorProto, including its own tag and length, up to the weights themselves. */
    private fun header(w: Weights): ByteArray {
        val rawSize = (w.raw.end - w.raw.body) / 2L
        val start = w.dims.fold(ByteArray(0)) { all, d -> all + tag(1, 0) + varint(d) } +
            tag(2, 0) + varint(FLOAT16) + message(8, (w.name + SUFFIX).toByteArray()) + tag(9) + varint(rawSize)
        return tag(5) + varint(start.size + rawSize) + start
    }

    /** NodeProto: input, output, name, op_type, attribute "to". */
    private fun cast(name: String): ByteArray {
        val to = message(1, "to".toByteArray()) + tag(3, 0) + varint(FLOAT) + tag(20, 0) + varint(2)
        return message(1, (name + SUFFIX).toByteArray()) + message(2, name.toByteArray()) +
            message(3, (name + SUFFIX + "_to_float").toByteArray()) + message(4, "Cast".toByteArray()) + message(5, to)
    }

    private const val SUFFIX = "__f16"

    private fun fields(b: ByteBuffer, from: Int, to: Int): List<Field> {
        val at = b.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        at.position(from)
        val all = mutableListOf<Field>()
        while (at.position() < to) {
            val start = at.position()
            val key = readVarint(at)
            val length = when ((key and 7).toInt()) {
                0 -> at.position().let { body -> readVarint(at); (at.position() - body).toLong().also { at.position(body) } }
                1 -> 8L
                2 -> readVarint(at)
                5 -> 4L
                else -> throw GradleException("Not an ONNX file")
            }
            val body = at.position()
            at.position(Math.addExact(body, Math.toIntExact(length)))
            all += Field((key ushr 3).toInt(), start, body, at.position())
        }
        return all
    }

    private fun readVarint(b: ByteBuffer): Long {
        var value = 0L
        var shift = 0
        while (true) {
            val byte = b.get().toLong()
            value = value or ((byte and 0x7f) shl shift)
            if (byte >= 0) return value
            shift += 7
        }
    }

    private fun varint(value: Long): ByteArray {
        var left = value
        val bytes = mutableListOf<Byte>()
        do {
            val more = left ushr 7 != 0L
            bytes += ((left and 0x7f) or (if (more) 0x80 else 0)).toByte()
            left = left ushr 7
        } while (more)
        return bytes.toByteArray()
    }

    private fun tag(field: Int, wire: Int = 2) = varint((field.toLong() shl 3) or wire.toLong())
    private fun message(field: Int, body: ByteArray) = tag(field) + varint(body.size.toLong()) + body

    private fun OutputStream.copy(from: ByteBuffer, start: Int, end: Int) {
        val part = from.duplicate()
        part.position(start)
        val buffer = ByteArray(1 shl 16)
        while (part.position() < end) {
            val n = minOf(buffer.size, end - part.position())
            part.get(buffer, 0, n)
            write(buffer, 0, n)
        }
    }
}

/** The licences and notices, for the app's own screen. */
@DisableCachingByDefault(because = "Only copies")
abstract class LegalAssets : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val texts: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val assets: DirectoryProperty

    @TaskAction
    fun copy() {
        val to = File(assets.get().asFile.apply { deleteRecursively() }, "legal").apply { mkdirs() }
        texts.forEach { it.copyTo(File(to, it.name)) }
    }
}

val unpackRuntime = tasks.register<UnpackAar>("unpackRuntime") {
    part.from(fetched("voiceRuntime", runtimePart))
    sha256.set(runtimePart.sha256)
    classes.set(layout.buildDirectory.file("voice/runtime/classes.jar"))
    libraries.set(layout.buildDirectory.dir("voice/runtime/jni"))
}

val unpackPhonemizer = tasks.register<UnpackAar>("unpackPhonemizer") {
    part.from(fetched("voicePhonemizer", phonemizerPart))
    sha256.set(phonemizerPart.sha256)
    classes.set(layout.buildDirectory.file("voice/phonemizer/classes.jar"))
    libraries.set(layout.buildDirectory.dir("voice/phonemizer/jni"))
}

val prepareModel = tasks.register<PrepareModel>("prepareModel") {
    part.from(fetched("voiceModel", modelPart))
    sha256.set(modelPart.sha256)
    speakers.set(shippedSpeakers)
    espeakFiles.set(englishEspeakFiles)
    assets.set(layout.buildDirectory.dir("voice/assets"))
}

val legalAssets = tasks.register<LegalAssets>("legalAssets") {
    texts.from("LICENSE", "THIRD_PARTY.txt", fileTree("licenses"))
    assets.set(layout.buildDirectory.dir("voice/legal"))
}

androidComponents {
    onVariants { variant ->
        // Compressed in the APK from GitHub: a third of the runtime's size to download. Play compresses every download itself,
        // so there they stay as they are, and Android runs them from the APK without a second copy on the device.
        variant.packaging.jniLibs.useLegacyPackaging.set(variant.flavorName == "full")
        variant.sources.jniLibs?.addGeneratedSourceDirectory(unpackRuntime, UnpackAar::libraries)
        variant.sources.jniLibs?.addGeneratedSourceDirectory(unpackPhonemizer, UnpackAar::libraries)
        variant.sources.assets?.addGeneratedSourceDirectory(prepareModel, PrepareModel::assets)
        variant.sources.assets?.addGeneratedSourceDirectory(legalAssets, LegalAssets::assets)
    }
}

dependencies {
    implementation(files(unpackRuntime.flatMap { it.classes }))
    implementation(files(unpackPhonemizer.flatMap { it.classes }))

    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.junit4)
}
