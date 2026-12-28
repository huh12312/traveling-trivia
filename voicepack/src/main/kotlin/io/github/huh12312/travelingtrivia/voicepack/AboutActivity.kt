package io.github.huh12312.travelingtrivia.voicepack

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * What Android opens as the engine's settings: what this is, a way to hear it, and whose work it is. In the version for
 * Google Play it is also what the launcher icon opens, and says more ([BuildConfig.STANDALONE]).
 */
class AboutActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private var test: Future<*>? = null

    /** Goes up with every start and stop, so that a test that was stopped no longer changes the screen. */
    private var turn = 0

    @Volatile
    private var track: AudioTrack? = null

    private val voices by lazy { findViewById<Spinner>(R.id.voices) }
    private val button by lazy { findViewById<Button>(R.id.test) }
    private val outcome by lazy { findViewById<TextView>(R.id.outcome) }
    private val busy by lazy { findViewById<View>(R.id.busy) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.about)
        findViewById<TextView>(R.id.version).text = getString(R.string.version, BuildConfig.VERSION_NAME)
        findViewById<TextView>(R.id.parts).text = getString(R.string.parts, BuildConfig.RUNTIME, BuildConfig.PHONEMIZER)
        voices.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, KokoroVoices.all.map {
            getString(if (it.locale.country == "GB") R.string.voice_british else R.string.voice_american, it.name)
        })
        button.setOnClickListener { if (test == null) startTest() else stopTest() }
        findViewById<Button>(R.id.licence).setOnClickListener { show(R.string.licence, "LICENSE") }
        findViewById<Button>(R.id.notices).setOnClickListener { chooseNotice() }
        findViewById<Button>(R.id.source).setOnClickListener {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.SOURCE_URL))) }
                .onFailure { Toast.makeText(this, BuildConfig.SOURCE_URL, Toast.LENGTH_LONG).show() }
        }
        if (BuildConfig.STANDALONE) explain()
    }

    /** What somebody needs who came from the store, and not from the trivia app or Android's settings. */
    private fun explain() {
        findViewById<Button>(R.id.system_settings).apply {
            visibility = View.VISIBLE
            setOnClickListener { openSystemSettings() }
        }
        findViewById<TextView>(R.id.source_offer).apply {
            visibility = View.VISIBLE
            text = getString(R.string.source_offer, BuildConfig.VERSION_NAME, BuildConfig.SOURCE_URL)
        }
        if (!Kokoro.runsHere(this)) {
            button.isEnabled = false
            voices.isEnabled = false
            outcome.setText(R.string.too_little_memory)
        }
    }

    /** Android has no public name for its text-to-speech settings. Where this one is unknown, they are under Accessibility. */
    private fun openSystemSettings() {
        for (action in listOf("com.android.settings.TTS_SETTINGS", Settings.ACTION_ACCESSIBILITY_SETTINGS)) {
            if (runCatching { startActivity(Intent(action)) }.isSuccess) return
        }
        Toast.makeText(this, R.string.no_system_settings, Toast.LENGTH_LONG).show()
    }

    override fun onStop() {
        stopTest()
        super.onStop()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    // ---- hearing it ----

    private fun startTest() {
        val voice = KokoroVoices.all[voices.selectedItemPosition.coerceAtLeast(0)]
        val sample = getString(R.string.sample)
        button.setText(R.string.stop)
        outcome.setText(R.string.preparing)
        if (BuildConfig.STANDALONE) busy.visibility = View.VISIBLE
        val mine = ++turn
        test = worker.submit {
            val said = try {
                speak(sample, voice) { stage -> runOnUiThread { if (turn == mine) show(stage) } }
            } catch (_: SpeechException) {
                getString(R.string.test_failed)
            } catch (_: InterruptedException) {
                null
            }
            runOnUiThread {
                if (turn != mine) return@runOnUiThread
                rest()
                if (said != null) outcome.text = said
                button.setText(R.string.test)
                test = null
            }
        }
    }

    private enum class Stage(val text: Int) { LOADING(R.string.loading), MAKING(R.string.making), PLAYING(R.string.playing) }

    private fun show(stage: Stage) {
        if (!BuildConfig.STANDALONE) return
        // TalkBack would talk over the voice.
        if (stage == Stage.PLAYING) outcome.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_NONE
        outcome.setText(stage.text)
        busy.visibility = if (stage == Stage.PLAYING) View.GONE else View.VISIBLE
    }

    private fun rest() {
        busy.visibility = View.GONE
        outcome.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }

    /** Speaks [text] and returns how quickly that went. Nothing is played before all of it is there, to measure it properly. */
    private fun speak(text: String, voice: KokoroVoice, onStage: (Stage) -> Unit): String? {
        val kokoro = Kokoro.get(this)
        onStage(Stage.LOADING)
        kokoro.prepare()
        onStage(Stage.MAKING)
        val sound = ByteArrayOutputStream()
        val started = SystemClock.elapsedRealtime()
        kokoro.speak(text, voice, 1f, wanted = { !Thread.currentThread().isInterrupted }) { sound.write(it); true }
        val took = (SystemClock.elapsedRealtime() - started) / 1000f
        if (Thread.interrupted()) return null
        val seconds = sound.size() / 2f / Kokoro.SAMPLE_RATE
        onStage(Stage.PLAYING)
        play(sound.toByteArray(), (seconds * 1000).toLong())
        val speed = getString(R.string.speed, seconds, took)
        return if (took > seconds) speed + " " + getString(R.string.slow) else speed
    }

    private fun play(sound: ByteArray, lengthMs: Long) {
        val new = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(Kokoro.SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(sound.size)
            .build()
        track = new
        try {
            new.write(sound, 0, sound.size)
            new.play()
            Thread.sleep(lengthMs + 200)
        } finally {
            track = null
            new.release()
        }
    }

    private fun stopTest() {
        test?.cancel(true)
        if (!button.isEnabled) return // The message about too little memory is there to stay.
        test = null
        turn++
        rest()
        button.setText(R.string.test)
        outcome.text = ""
    }

    // ---- whose work it is ----

    private fun chooseNotice() {
        val files = assets.list("legal").orEmpty().filter { it != "LICENSE" }.sortedBy { it != "THIRD_PARTY.txt" }
        AlertDialog.Builder(this)
            .setTitle(R.string.notices)
            .setItems(files.map { it.removeSuffix(".txt").replace('_', ' ') }.toTypedArray()) { _, which -> show(R.string.notices, files[which]) }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    /** Line by line, because some of these texts are far too long for one view. */
    private fun show(title: Int, file: String) {
        val lines = assets.open("legal/$file").bufferedReader().use { it.readLines() }
        val list = ListView(this).apply {
            divider = null
            adapter = ArrayAdapter(this@AboutActivity, R.layout.line, lines)
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        AlertDialog.Builder(this).setTitle(title).setView(list).setPositiveButton(R.string.close, null).show()
    }
}
