# Reading questions aloud

The host's device can read a hosted game out: each question, its options, the answer and the winner. The code is in
`app/.../voice/`. Two interfaces keep it open: a `VoiceEngine` turns text into a clip, a `ClipOutput` plays clips.

```
RoomSnapshot → Narrator → Script + SpeechText → ClipShelf → VoiceEngine → file → ClipOutput
                  └→ GameSession.setLeadIn (how long the question's clock waits)
```

## What is said, and when

| When | What |
|---|---|
| A question appears | The prompt, after 0.25 s. Options are not on screen yet and the clock stands still |
| The clock has started | "A: Venus. B: Mars. …" in the order shown, after 0.45 s. Nothing for a question to be typed |
| The reveal | "The answer is Mars.", after 1.2 s, so the chime goes first. The explanation follows if that is switched on |
| The end | "Sam wins!" or "It's a tie!", after 3 s, when the podium has got to first place |

- **Only what is on screen is said.** The narrator speaks from the room's snapshot. The clip with the answer is made while the
  question is open, because the host's device picked the questions and knows it, but is not played before the reveal.
- A change of phase or question cuts the voice off. Changes within a question, such as someone answering, do not.
- `SpeechText` rewrites what reads well and sounds bad: symbols, abbreviations, initials, brackets, gaps, Roman numerals,
  emoji. An engine gets text that is ready to be spoken.
- The app's own sounds are turned down while the voice speaks.
- Guests' devices say nothing, and solo games are not read.

## The clock

The speed bonus rewards quick answers, so the clock waits for the prompt. Rooms have always opened a question with a short
lead-in. The host can now ask for a longer one: `GameSession.setLeadIn(questionIndex, ms)`.

1. During a reveal the next prompt is made into a clip. The room is asked for the estimated time at once, and for the real one
   (clip + 0.25 s before + 0.35 s after + the output's delay) when the clip is there.
2. If the question appears first, or something changes, the lead-in under way is moved.
3. The options are read with the clock running. Everybody can see them, and holding them back for another 5 to 10 seconds
   would drag.

The room is in charge of the clock throughout: the lead-in ends by itself, is never shorter than the usual one and never
longer than 20 seconds (`Pacing.MAX_SPOKEN_LEAD_IN_MS`). Without a clip after 4 seconds the question goes on in silence, and
after a failure the next one opens at its usual pace. So does everything else when the voice is off or the app is not in front.

**Compatibility.** The protocol version stays 2. The host sends one new message, `{"type":"leadIn","questionIndex":3,"ms":7000}`,
which an older room server ignores: its clock then does not wait, and the reading goes on into the answering time. Guests get
nothing new. They see a larger `leadInMs`, a field they have had since protocol 2, and already wait for the snapshot in which
it is 0.

## Adding an engine

Such as Kokoro, a neural voice that runs on the device.

1. Implement `VoiceEngine`:
   - `id`: short, constant, without a slash. Settings stores a voice as `id/voice`.
   - `voices()`: only those that can be used right now. Give each a `name` ("Bella"), or it is named after its country. Throw
     `VoiceException(NO_VOICE)` while the model has not been downloaded.
   - `synthesize(text, voice, speed, into)`: write a complete file to `into` and return a `SpokenClip` with its exact length.
     For PCM, write a WAV and return `WavFile.read(into)`. Work off the main thread, stop when cancelled, and
     throw `VoiceException` on failure. It is never called twice at once, and gets 10 seconds.
   - `release()`: called when a game has ended. Unload the model.
2. Add it to `engines` in `HostVoice`, **after** `AndroidVoiceEngine`: the first is the one used for "Automatic", and when the
   engine that was chosen no longer exists.
3. It is now in the voice picker, with its voices. A download screen of its own can call `HostVoice.refresh()` when it is done.
4. When its download is deleted, set the stored voice back to empty. An engine that is there but throws is reported to the host and the
   game goes on in silence; the narrator does not change to another engine by itself.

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
