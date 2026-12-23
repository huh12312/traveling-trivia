# Traveling Trivia

Themed trivia for Android phones and tablets. Play solo, or with up to eight friends: one phone hosts
the game and everyone else joins it over the same Wi-Fi, with no account and no server to set up.

- **Eleven bundled themes**, 200 fact-checked questions each (2,200 in all): Harry Potter, Sailor Moon,
  Lord of the Rings, Pokémon, Disney, Pixar, Frozen, Cars, Shrek, Super Mario and The Legend of Zelda.
- **Your game, your rules**: 5–30 questions, easy to expert, one theme or several, multiple choice,
  typed answers, or a mix.
- **Play with friends**: live rooms, a timer, a speed bonus, a scoreboard after every question, a
  tie-break if scores are level, and a podium with awards at the end.
- **Fair questions**: a game never includes one question that gives away another, and you can flag
  anything that looks wrong and send the report back.
- **Make your own themes**: paste your own Claude, OpenAI or OpenRouter API key and the app researches
  a topic and writes new questions for it.

Traveling Trivia is an unofficial, fan-made game. It is not affiliated with, endorsed by, or sponsored
by the owners of any franchise its questions are about, and it contains no franchise artwork or logos.

## Install

Download the latest `TravelingTrivia-<version>.apk` from the
[Releases page](https://github.com/huh12312/traveling-trivia/releases) on your Android device and open
it. Android will ask you to allow installs from your browser or file manager the first time.
Requires Android 8.0 or newer.

## Playing with friends

One person taps **Host a game**, picks the settings, and gets a four-letter room code.

| Where your friends are | How they join |
|---|---|
| On the same Wi-Fi | **Join a game** → the host's game appears in the list → tap it. |
| Same Wi-Fi, but the game doesn't appear | Some routers block device discovery. Type the address and room code shown on the host's lobby screen. |
| No Wi-Fi at all (a car, a plane) | The host turns on **Let friends join without Wi-Fi** in the lobby. Friends sitting close by choose **Join a game**, allow Bluetooth search, and tap the game. See below. |
| Somewhere else, and you all use [Tailscale](https://tailscale.com) | Type the host's Tailscale address (shown on the host's lobby screen) and the room code. |
| Somewhere else, no Tailscale | Run the room server below and share its public address. |

Tapping a game in the list tries every way to reach the host, first over the network (Tailscale included)
and then over Bluetooth if it was found that way too, so a VPN or a guest Wi-Fi that keeps devices apart need not stop you.

The host's phone is the game server, so the host should keep the app open until the game ends.

### Keeping a friend's themes

If the host plays with themes they made, or questions they added to a bundled one, friends in the room can
tap **Save** in the lobby or on the final scores to keep them for good, play them offline and pass them on in
their own games. The host can turn this off with **Let friends keep my themes** in the lobby. A theme can't be
saved while a game is on, since it holds the answers.

### Without Wi-Fi

Playing with no network uses Bluetooth, through Google's Nearby Connections. Wi-Fi and Bluetooth
players can share a room. Anyone close by can join, so the host can remove a player at any time, and
that device can't rejoin the game.

- Every device needs Google Play services. Without it the app leaves the option out, and everything
  else works as usual.
- The app asks for the "Nearby devices" permission. Android 12 also asks for "Location", and Android 11
  and older ask only for that and need location switched on. The app never reads your location.
- In airplane mode, switch Bluetooth back on.
- Up to about 5 players close together is a sensible limit. A full room of 8 is at the edge of what
  the technology can do and has not been tested.

### Optional: a room server for friends anywhere

The same game server that runs inside the app can run on any always-on machine. Nothing is stored on
it; rooms live in memory and vanish when they empty.

```sh
docker build -f server/Dockerfile -t traveling-trivia-server .
docker run -d --restart unless-stopped -p 47600:47600 traveling-trivia-server
```

To give it a public address without opening a port on your router, put a tunnel in front of it, for
example [Tailscale Funnel](https://tailscale.com/kb/1223/funnel):

```sh
tailscale funnel 47600
```

Then in the app choose **Host a game → Friends on a different network? → Host through a room server**
and enter the address the tunnel printed (for example `https://my-pc.tailnet-name.ts.net`). Friends
type the same address and the room code.

The server has no accounts and no rate limiting. A room code is all it takes to join a game, so share
the address only with people you want to play with.

## Creating themes with AI

In **Settings → AI question writer**, choose Claude, OpenAI or OpenRouter and paste an API key. Then use
**Create theme** on the theme picker, or **Add questions with AI** on an existing theme.

- The key is stored encrypted on your device and is only ever sent to the provider you chose.
- Each generation makes several requests to your provider and is billed to your account by them.
  Researching and writing a theme can take a few minutes.
- With **Double-check questions** on (the default), a second pass answers every new question without
  seeing the answer key and drops any it disagrees with or finds ambiguous. It uses roughly a third
  more tokens.
- You review the questions before they are saved, and you can flag any question during play to hide
  it from future games.
- AI-written questions are not fact-checked by a person. The bundled themes were.

## Building from source

Requirements: JDK 21 and the Android SDK (API 37.2 platform).

```sh
./gradlew :app:assembleDebug          # debug APK in app/build/outputs/apk/debug
./gradlew :core:test :llm:test :app:testDebugUnitTest   # engine, networking, AI and app tests
python3 tools/validate_packs.py       # check the question packs
```

Pushing a tag such as `v0.1.0` makes GitHub Actions build a signed APK and attach it to a release.
Signing needs the `TT_KEYSTORE_BASE64`, `TT_KEYSTORE_PASSWORD`, `TT_KEY_ALIAS` and `TT_KEY_PASSWORD`
repository secrets; without them CI still builds an unsigned APK.

## Project layout

| Path | What it is |
|---|---|
| `app/` | The Android app (Kotlin, Jetpack Compose, Material 3). |
| `core/` | Pure-Kotlin game rules, the room engine, the embedded WebSocket room server and client. |
| `llm/` | Question generation through Claude, OpenAI and OpenRouter. |
| `server/` | A small launcher and Dockerfile that run the room server on its own. |
| `content/packs/` | The bundled question packs. Format: [`content/SCHEMA.md`](content/SCHEMA.md). |
| `docs/DESIGN.md` | The visual and interaction design reference. |
| `tools/validate_packs.py` | Structural checks for question packs. |
| `tools/make_sounds.py` | Synthesises the app's sound effects from scratch. |

## Adding or fixing questions

Packs are plain JSON. Edit a file in `content/packs/`, run `python3 tools/validate_packs.py`, and open
a pull request. Corrections to wrong or ambiguous questions are especially welcome; please cite a
source.

Found a problem while playing? Flag the question in the app, then use **Settings → Flagged questions**
to share the report or open an issue here with the details filled in.

## Fonts and sounds

The app bundles Fredoka and Atkinson Hyperlegible Next, both under the SIL Open Font License. Their
licence texts are in [`licenses/`](licenses/). The sound effects are generated by
`tools/make_sounds.py`; none are sampled from anywhere.
