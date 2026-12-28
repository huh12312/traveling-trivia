# Reading questions aloud

The host's device can read a hosted game out: each question and the winner, and at the reveal the answer and its
explanation if the host asks for them. The options are never read. The code is in
`app/.../voice/`. Two interfaces keep it open: a `VoiceEngine` turns text into a clip, a `ClipOutput` plays clips.

```
RoomSnapshot → Narrator → Script + SpeechText → ClipShelf → VoiceEngine → file → ClipOutput
                  └→ GameSession.setLeadIn (how long the question's clock waits)
```

## What is said, and when

| When | What |
|---|---|
| A question appears | The prompt, after 0.25 s. Options are not on screen yet and the clock stands still |
| The clock has started | Nothing. The time on the clock is for thinking |
| The reveal | Nothing, unless switched on: "The answer is Mars." after 1.2 s, so the chime goes first, and then the explanation. Each has its own switch |
| The end | "Sam wins!" or "It's a tie!", after 3 s, when the podium has got to first place |

- **Only what is on screen is said.** The narrator speaks from the room's snapshot. If the answer is to be said, its clip is
  made while the question is open, because the host's device picked the questions and knows it, but it is not played before
  the reveal.
- A change of phase or question cuts the voice off. Changes within a question, such as someone answering, do not.
- `SpeechText` rewrites what reads well and sounds bad: symbols, abbreviations, initials, brackets, gaps, Roman numerals,
  emoji. An engine gets text that is ready to be spoken.
- The app's own sounds are turned down while the voice speaks.
- Guests' devices say nothing, and solo games are not read.

## The clock

The clock of a question starts when the voice has finished reading it. That is a rule, not a setting: the speed bonus rewards
quick answers, and nobody should have to answer over the voice. Rooms have always opened a question with a short lead-in. The host can now ask for a longer one: `GameSession.setLeadIn(questionIndex, ms)`.

1. During a reveal the next prompt is made into a clip. The room is asked for the estimated time at once, and for the real one
   (clip + 0.25 s before + 0.35 s after + the output's delay) when the clip is there.
2. If the question appears first, or something changes, the lead-in under way is moved. While a clip is still being made,
   the room is asked to wait for the 4 seconds a clip is given to turn up as well, so that a late one is not read over a
   clock that has already started.
3. Once the clock runs, the voice does not start on that question any more: not when it is switched on in the middle of
   one, and not when the host comes back to the app.

The room is in charge of the clock throughout: the lead-in ends by itself, is never shorter than the usual one and never
longer than 20 seconds (`Pacing.MAX_SPOKEN_LEAD_IN_MS`). Without a clip after 4 seconds the question goes on in silence, and
after a failure the next one opens at its usual pace. So does everything else when the voice is off or the app is not in front.

**Compatibility.** The protocol version stays 2. The host sends one new message, `{"type":"leadIn","questionIndex":3,"ms":7000}`,
which an older room server ignores: its clock then does not wait, and a prompt that was begun goes on into the answering time. Guests get
nothing new. They see a larger `leadInMs`, a field they have had since protocol 2, and already wait for the snapshot in which
it is 0.

## Adding an engine

An engine in the app itself has to be under a licence that goes with Apache-2.0 and Google's Play services. Kokoro's
pronunciation is not, which is why it is an app of its own: see [the better voice](#the-better-voice).

1. Implement `VoiceEngine`:
   - `id`: short, constant, without a slash. Settings stores a voice as `id/voice`.
   - `voices()`: only those that can be used right now. Give each a `name` ("Bella"), or it is named after its country. Throw
     `VoiceException(NO_VOICE)` while the model has not been downloaded.
   - `synthesize(text, voice, speed, into)`: write a complete file to `into` and return a `SpokenClip` with its exact length.
     For PCM, write a WAV and return `WavFile.read(into)`. Work off the main thread, stop when cancelled, and
     throw `VoiceException` on failure. It is never called twice at once, and gets
     `clipTimeoutMs`, 10 seconds unless you say otherwise.
   - `release()`: called when a game has ended. Unload the model.
2. Add it to `engines` in `HostVoice`, **after** the first `AndroidVoiceEngine`. That one is used for "Automatic", and when the
   engine that was chosen no longer exists or says it has no voice.
3. It is now in the voice picker, with its voices. A download screen of its own can call `HostVoice.refresh()` when it is done.
4. When its download is deleted, set the stored voice back to empty. An engine whose `voices()` works but whose
   `synthesize` fails is reported to the host and the game goes on in silence.

If it is slower than real time, the clips still have the whole reveal to be made in. The first question has only the time
since the host tapped Start.

## Outputs

There are two, in this order: `TvClipOutput`, then `PhoneClipOutput`. The TV one hands a clip's bytes to `TvAudio`
(docs/TV.md), which is ready while a Chromecast shows the game or a browser has had its sound turned on, and then waits
for the clip's length. Its `startDelayMs` is a guess until it has been timed on a real Chromecast.

## Adding an output

1. Implement `ClipOutput`:
   - `ready`: true while a clip would be heard. When it turns false the narrator moves to the next output and starts the sentence
     again there. An output that finds out it is broken should turn it false.
   - `startDelayMs`: how long the sound takes to start. The clock waits for it.
   - `play(clip)`: return when the clip has been **heard**, not when it has been sent. True if it was heard to the end. If the far
     end does not report back, wait for `startDelayMs + clip.durationMs`. Being cancelled means stop.
   - `stop()`: silence at once.
2. Put it **before** `phone` in `outputs` in `HostVoice`. The narrator uses the first that is ready.

Serve a clip only once it has been given to `play`. The clip with the answer is on the disk before the reveal.

A clip's `file` stays for as long as it is among the last dozen made and the game is on, so it can be served over HTTP. With the phone's own
voice it is an uncompressed WAV, about 48 KB per second. The phone output is not ready while the app is in the background; a
TV's can be, since nobody needs the phone in front to hear it.

## The phone's own voice

`AndroidVoiceEngine` uses `TextToSpeech.synthesizeToFile`, not `speak()`: a file has a known length, can be made in advance and can go
elsewhere. It offers the installed English voices that need no network. The manifest has to declare the `TTS_SERVICE` query,
or Android 11 and later say there is no engine.

To follow what it does: `adb logcat -s Voice`. It logs lengths and times, never the text.

## The better voice

`voicepack/` is a second Android app, **Traveling Trivia Voice**: eight English voices of
[Kokoro](https://huggingface.co/hexgrad/Kokoro-82M), a neural network that runs on the device. It is a text-to-speech engine like
any other, so other apps can use it too. It has no permissions, not even for the network.

It comes in two flavors, the same program for two stores:

| Flavor | Package | Where it is from | Launcher icon |
|---|---|---|---|
| `full` | `io.github.huh12312.travelingtrivia.voice` | GitHub releases, installed by the trivia app | No |
| `play` | `org.thebrutus.travelingtrivia.voice` | [Google Play](#the-app-on-google-play), as an app of its own | Yes |

What follows is about both, but the first two points of "How it plugs in" and "Releasing it" are about `full`.

**It is a separate program under the GPL-3.0**, because it includes espeak-ng. The trivia app is Apache-2.0 and links Google's
closed Play services, which GPL code may not be combined with. So keep them apart: no shared code, no library from one in the
other, no contact but Android's public `TextToSpeech` API.

### How it plugs in

- `HostVoice` has a second `AndroidVoiceEngine`, tied to the voice pack's package. Its id is `kokoro`; a voice is stored as `kokoro/af_heart`.
- `VoicePack` in the app knows whether it is installed. When it has gone, the stored voice goes back to Automatic. It downloads and
  installs with the classes of the app's own updater (`update/`), which want the voice pack's package name and **the same signing key as
  the app's**. A debug app therefore only installs a debug voice pack.
- It is looked for only when the player asks, in the list of releases, by its tag: `voice-v1.2.3`, with a file called
  `TravelingTriviaVoice-*.apk`.
- The model takes 2 to 5 seconds to load and about 500 MB of memory. It is loaded for the first clip, normally in the lobby, and let go
  of after 3 minutes of silence, when nobody is connected, or when Android runs short. Below 3 GB of memory it does not start.
- A clip in the making cannot be interrupted, only the next piece of it (up to 180 characters). That is why this engine gets 30 seconds:
  giving up sooner only makes the next clip late as well.
- "Test voice" measures. If a second sentence takes longer to make than to say, Settings says this voice may be too slow.

### What it is made of

| Part | Version | Licence |
|---|---|---|
| [Kokoro 82M](https://huggingface.co/hexgrad/Kokoro-82M), as exported by sherpa-onnx (`kokoro-multi-lang-v1_0`) | 1.0 | Apache-2.0 |
| [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx), with ONNX Runtime 1.28.2 (MIT) | 2.0.4 | Apache-2.0 |
| [piper-phonemize](https://github.com/csukuangfj/piper-phonemize), with espeak-ng 1.52.0.1 | 1.6.1 | GPL-3.0 |

The full list is `voicepack/THIRD_PARTY.txt`, which the app shows as well.

Why it is like this, as measured in December 2026:

- **espeak-ng.** sherpa-onnx 2 no longer contains it and looks words up in a list instead, leaving out those it does not find. 61% of our
  prompts have such a word (Shrek, Pokémon). A speech recogniser got 8.8% of the words wrong that way, 3.4% with espeak-ng's
  pronunciation. A replacement under a permissive licence would let all this move into the app.
- **16-bit weights.** The build stores the 326 MB of weights as 16-bit numbers, 163 MB, and the runtime widens them again on loading.
  Speed and recognition errors stayed the same. The project's 8-bit model is 114 MB but took more than twice as long.
- **Speed**, as time to make a clip divided by its length: 0.8 on a 2019 laptop (Ryzen 5 3501U), 0.95 to 1.15 in an emulator on it. **No
  phone has been measured.** Others report 1.1 for an earlier Kokoro on a Galaxy S10. In an emulated game, which also has to
  draw the screen without a graphics chip, the first two prompts came too late and the rest were read.
- **Threads.** As many as there are fast cores, 2 to 4, with one core left for the screen.

### What espeak-ng gets to see

Any app may bind to a text-to-speech engine, so the voice pack has to expect any text, and espeak-ng 1.52.0.1 is C code from May 2023
that does not check all its buffers. `EspeakInput` stands in front of it. It takes out control characters (byte 1 starts an embedded command, which is the
way to CVE-2023-49994; byte 2 starts raw phonemes) and scripts an English voice cannot read, breaks up endless words and abbreviations, and hands
over at most 250 bytes at a time and 4000 characters in all. No prompt, answer or explanation of the bundled themes is changed by it.

This was found by building the pinned source with AddressSanitizer on a PC, with the voice pack's own data. Without `EspeakInput`,
`\u0001B!!!…`, `[\u0002…`, `s's's's…` and `a.a.a.…` write out of bounds. With it, 100,000 random and hostile parts did not.
What remains are reads of one or five bytes just outside a buffer on the stack. So keep `EspeakInput` in front of every call, also after the upgrade.

**The upgrade, still to be done.** It is not a change of version: espeak-ng comes ready-made inside piper-phonemize's AAR, and 1.6.1, the
latest release in December 2026, is built from this same source. So the AAR has to be built by us, or by its author if asked:

1. Fork `csukuangfj/piper-phonemize` at `v1.6.1`. In its `CMakeLists.txt`, set `espeak_ng_URL` to
   `https://github.com/espeak-ng/espeak-ng/archive/10da8e2886b576196784534e7baad2776406018a.zip` and `espeak_ng_HASH` to
   `SHA256=e9dfc86918106bbbecc29ebc078e65ddbbc616ecfda82e31c83114d931016d85`, and the paths below them to match. The official project now has
   `espeak_TextToPhonemesWithTerminator`, for which the fork was needed. Its 1.52.0 release does not, and has only the fixes of 2023:
   the ones for abbreviations, suffixes and the table of words are from 2026.
2. The official project has other build options. Next to `BUILD_ESPEAK_NG_EXE` and `BUILD_ESPEAK_NG_TESTS`, which it does not know, set
   `COMPILE_INTONATIONS` and `ENABLE_TESTS` to `OFF`. It always builds its command-line program and speechPlayer; if that gets in the way, take
   `espeak-ng-bin` out.
3. Build the AAR with that project's own workflow, `.github/workflows/android.yaml`, which runs on GitHub. It must
   make libraries aligned to 16 KB. Attach it to a release of the fork, under a version of its own such as 1.6.1.1.
4. Point the `piper-phonemize.release` line in `settings.gradle.kts` at the fork, and follow "Bumping versions" below. In `sources.sh`, the
   repositories change as well as the commits.

The data does not have to change: this commit reads the files that come with the model, and on a PC it gave the same phonemes as now for
all prompts and explanations of the bundled themes.

### Bumping versions

The build downloads the parts from their projects' GitHub releases into Gradle's cache, and stops if a file's SHA-256 is not the
one in `voicepack/build.gradle.kts`. A mismatch without a version change means that somebody replaced the file: find out why before
you accept it. The model's release is one that its project does add to and correct.

1. Change the version and the checksum of the `Part` in `voicepack/build.gradle.kts` (`sha256sum` of the file, or `digest` in GitHub's API).
2. For piper-phonemize, look up in its `CMakeLists.txt` which espeak-ng commit it builds.
3. Put the same commits in `voicepack/sources.sh`, and versions and licences in `voicepack/THIRD_PARTY.txt` and `voicepack/licenses/`.
4. A new model may number its voices or phonemes differently: check `KokoroVoices` and `Phonemes`.
5. `./gradlew :voicepack:testFullDebugUnitTest :voicepack:lintFullDebug :voicepack:assembleFullDebug`, and the same with `Play` for
   `Full`. Install one and listen to every voice.

### Releasing it

Push a tag such as `voice-v1.0.0`, each number below 100. `.github/workflows/voice.yml` tests, builds and signs it, and publishes
`TravelingTriviaVoice-1.0.0.apk` with the source of its GPL parts, which must stay there for as long as the APK does.

It is published as a **pre-release, so that it never becomes the repository's latest release**: that is where the trivia app looks for
its own updates. Leave it a pre-release. The workflow checks, and turns it into a draft if it did become the latest. App releases
(`v0.5.0`, `build.yml`) must not carry the voice pack's APK.

### The app on Google Play

The `play` flavor has to make sense to somebody who has only seen its page in the store. `AboutActivity` is its launcher screen as well as
the engine's settings: what it is, a sample of each voice, a button for Android's text-to-speech settings, and the licences. On a device
with less than 3 GB of memory it says so and offers no sample. All this is behind `BuildConfig.STANDALONE` or in `voicepack/src/play/`; the
rest is shared.

**The source.** The GPL wants the source of every version to be on offer. The Play app names the tag of its own version,
`voice-v1.2.3`, and links to the GitHub release of that name, which has the code and `TravelingTriviaVoice-1.2.3-sources.tar`. So:

- Upload only bundles that a `voice-v…` tag has built, and leave that release and its tag there for as long as anybody can have the version.
- Every upload needs a new tag, which also gives it the higher version code that Play demands. The code comes from the tag, as for `full`.
- Put the address of the source on the store page too.

**Uploading.** The run of `voice.yml` for a tag has the bundle as an artifact, `TravelingTriviaVoice-play`; it is not part of the GitHub
release. GitHub deletes artifacts after a while (90 days by default). It is signed with the same key as the APKs, which for Play is only the upload key.

**The bundle**, measured in December 2026 with bundletool 1.18.3: 166.3 MB to download on an arm64-v8a device. Play allows
[500 MB for the base module](https://support.google.com/googleplay/android-developer/answer/9859372), so the model is simply in there, without an asset pack.

- The native libraries are not compressed in the APKs that Play makes: Android runs them from there without unpacking a second copy, and
  Play compresses the download anyway. In the APK from GitHub they are compressed, because nobody else does it.
- The model is not compressed either, so that it can be mapped into memory instead of unpacked into it.
- The libraries are aligned to 16 KB, in the ELF files and in the APKs.
- Release builds are arm64-v8a only. Play does not offer the app to devices with only 32-bit ARM or only x86.

To test the bundle, with [bundletool](https://github.com/google/bundletool/releases) and a device attached:

```
./gradlew :voicepack:bundlePlayRelease        # or bundlePlayDebug, which has x86_64 for the emulator
java -jar bundletool.jar build-apks --connected-device --bundle=voicepack/build/outputs/bundle/playRelease/voicepack-play-release.aab --output=/tmp/voice.apks
java -jar bundletool.jar install-apks --apks=/tmp/voice.apks
java -jar bundletool.jar get-size total --apks=/tmp/voice.apks
```

Without `keystore.properties` or the signing variables the bundle is unsigned. bundletool then signs what it makes of it with the debug
key, but Play takes no unsigned bundle. For the 16 KB check, unpack the APKs with bundletool's `extract-apks` and run
`zipalign -c -P 16 -v 4` on each.
