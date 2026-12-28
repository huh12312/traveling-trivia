<p align="center">
  <img src="docs/brand/logo.webp" width="240" alt="Traveling Trivia logo: a globe with a map pin over a neon road">
</p>

# Traveling Trivia

Themed trivia for Android phones and tablets. Play solo, or with up to eight friends: one phone hosts
the game and everyone else joins it over Wi-Fi, Bluetooth or the internet, with no account and no server
you have to set up. Friends with an iPhone, or without the app, can play in a web browser.

- **69 bundled themes**, 200 fact-checked questions each (13,800 in all):
  - *Animation:* Disney, Pixar, Frozen, Cars, Shrek, Sailor Moon, Futurama, Rick and Morty,
    The Simpsons, Bluey, Studio Ghibli, SpongeBob SquarePants, Avatar: The Last Airbender
  - *Movies & pop culture:* Harry Potter, Lord of the Rings, Star Wars, The Matrix, The Mummy,
    Marvel Movies, DC Movies, 2000s Movies, Entertainment, Pop Culture, 80s Pop Culture,
    90s Pop Culture, 90s Movies, Jurassic Park, Indiana Jones
  - *TV shows:* The Big Bang Theory, Breaking Bad, Battlestar Galactica, Friends, The Office,
    Game of Thrones, Star Trek, Stranger Things
  - *Video games:* Pokémon, Super Mario, The Legend of Zelda, Minecraft, Video Games
  - *Music:* Classic Rock, The Beatles, Pop Hits, Hip-Hop & R&B, 2010s EDM
  - *Sports:* Sports & Leisure, NFL Football, NBA Basketball, World Soccer
  - *Knowledge:* General Knowledge, American History, US Presidents, World History, Geography,
    Science & Nature, Animals, Dinosaurs, The Human Body, Space & Astronomy, Technology & the Internet,
    Artificial Intelligence, Arts & Literature, Words & Language, Mythology, International Cuisines
  - *Business & money:* Financial Services, Corporate America, Corporate Jargon
- **Easy to find**: themes are a compact list, grouped into categories such as Animation, TV shows and
  Knowledge that fold away with a tap. Jump to one category or search by name; themes you made are
  listed first.
- **Your game, your rules**: 5–30 questions, easy to expert, one theme or several, multiple choice,
  typed answers, or a mix.
- **Play with friends**: live rooms, a timer, a speed bonus, a scoreboard after every question, a
  tie-break if scores are level, and a podium with awards at the end.
- **iPhones welcome**: friends without the app [play in their browser](#play-from-an-iphone-or-any-browser); they scan a
  code or open a link.
- **Fair questions**: a game never includes one question that gives away another, and you can flag
  anything that looks wrong and send the report back.
- **Neon by default, light when you need it**: a dark, high-contrast look, with a light one in Settings for bright sunlight.
- **Make your own themes**: paste your own Claude, OpenAI or OpenRouter API key and the app researches
  a topic and writes new questions for it. Friends you play with can keep the themes you made.

Traveling Trivia is an unofficial, fan-made game. It is not affiliated with, endorsed by, or sponsored
by the owners of any franchise its questions are about, and it contains no franchise artwork or logos.

## Screenshots

<p align="center">
  <img src="docs/screenshots/home.png" width="24%" alt="Home screen with Play solo, Host a game and Join a game">
  <img src="docs/screenshots/themes.png" width="24%" alt="Compact theme list grouped by category, with a search box and category chips">
  <img src="docs/screenshots/setup.png" width="24%" alt="Game setup: themes, number of questions, difficulty and answer style">
  <img src="docs/screenshots/question.png" width="24%" alt="A multiple-choice question with the timer running">
</p>
<p align="center">
  <img src="docs/screenshots/answer.png" width="24%" alt="A correct answer with its points and explanation">
  <img src="docs/screenshots/lobby-host.png" width="24%" alt="The host's lobby with the room code and joining options">
  <img src="docs/screenshots/scoreboard.png" width="24%" alt="After a question in a hosted game: who picked what">
  <img src="docs/screenshots/results.png" width="24%" alt="Final results with a podium and awards">
</p>
<p align="center">
  <img src="docs/screenshots/tablet-question.png" width="49%" alt="A question on a tablet">
  <img src="docs/screenshots/tablet-scoreboard.png" width="49%" alt="Answer and scoreboard side by side on a tablet">
</p>

## Install

Download the latest `TravelingTrivia-<version>.apk` from the
[Releases page](https://github.com/huh12312/traveling-trivia/releases) on your Android device and open
it. Android will ask you to allow installs from your browser or file manager the first time.
Requires Android 8.0 or newer.

### Updating

<p align="center">
  <img src="docs/screenshots/settings-updates.png" width="30%" alt="App updates in Settings: a newer version is available, with a Download and install button">
</p>

**Settings → App updates** shows the version you have and lets you check for a newer one. If there is one,
**Download and install** fetches it from this repository's Releases page, checks it, and hands it to
Android, which asks you to confirm. The first time, Android also asks you to allow Traveling Trivia to install
apps. Once the app has updated itself, newer Android versions may stop asking you to confirm later updates.
The app closes to finish; open it again afterwards. Your themes and settings are kept.

- About once a day, when you open the app, it asks GitHub's public API which version is the latest. That
  request goes to GitHub and nowhere else, and says nothing about you or your device beyond what any web
  request reveals, such as your IP address. Nothing is downloaded until you tap the button.
- To stop the daily check, turn off **Check for updates automatically** in the same place. You can still
  check by hand.
- A copy you built yourself is signed with a different key, so it can't update itself to a release. Remove it and
  install the release instead; that deletes its themes and settings.

## Playing with friends

One person taps **Host a game**, picks the settings, and gets a four-letter room code. Up to eight
people can play. There are five ways for everyone else to reach that game; pick the first one that
fits where you are.

| | Way to connect | Use it when | What it needs | Where the game runs |
|---|---|---|---|---|
| 1 | **Same Wi-Fi** | You are all in one home, office or hotel room | Everyone on the same Wi-Fi network | On the host's phone |
| 2 | **Phone hotspot** | There is no Wi-Fi, but someone can share theirs | Friends join the host's hotspot | On the host's phone |
| 3 | **Bluetooth** | No network at all: a car, a plane, a campsite | Bluetooth on, Google Play services, players close together | On the host's phone |
| 4 | **Tailscale** | You are in different places and all use [Tailscale](https://tailscale.com) | Everyone signed in to the same Tailscale network | On the host's phone |
| 5 | **Room server** | You are in different places and not everyone has Tailscale | One always-on computer running the room server, with a public address | On that computer |

In options 1 to 4 the host's phone *is* the game server, so the host should keep the app open until
the game ends. Nothing needs to be installed or run anywhere else.

Tapping a game in the **Join a game** list tries every way to reach the host: first over the network
(Tailscale included), then over Bluetooth if the game was found that way too. A VPN or a guest Wi-Fi
that keeps devices apart need not stop you.

### 1. Same Wi-Fi

Friends open **Join a game**, see the host's game in the list, and tap it. That is all.

If the game doesn't appear, the router is probably blocking device discovery (common on guest and hotel
networks). Friends can still join by typing the address and room code shown on the host's lobby screen.
If the network keeps devices from talking to each other at all, use the hotspot or Bluetooth instead.

Connections on a local network are not encrypted, so play on networks you trust.

### 2. Phone hotspot

The host turns on their phone's hotspot and hosts as usual; friends connect to the hotspot and join
exactly as on Wi-Fi. No mobile data is used by the game itself. This has not been tested as widely as
the other options: if the game doesn't appear, type the address from the host's lobby, or use Bluetooth.

### 3. Bluetooth, with no network at all

The host turns on **Let friends join without Wi-Fi** in the lobby. Friends sitting close by choose
**Join a game**, allow the Bluetooth search, and tap the game. Wi-Fi and Bluetooth players can share a
room. Details and limits are under [Bluetooth details](#without-wi-fi-bluetooth-details) below.

### 4. Tailscale, between different networks

If everyone has [Tailscale](https://tailscale.com) on their phone and is in the same Tailscale network,
the host's lobby shows a second address labelled **From anywhere with Tailscale**. Friends type that
address and the room code in **Join a game**. This works from anywhere, including over mobile data,
and Tailscale encrypts the connection.

A phone cannot publish itself to people *outside* Tailscale (Tailscale's Android app has no Funnel),
which is what the room server is for.

### 5. A room server, for friends anywhere

When friends are scattered and don't share a Tailscale network, run the small room server on any
always-on computer and give it a public address. Every phone, the host's included, connects out to it,
so it works from any Wi-Fi or mobile data. Setup is under
[A room server for friends anywhere](#optional-a-room-server-for-friends-anywhere) below.

### Play from an iPhone or any browser

Friends without the app can play in the web browser of an iPhone, a tablet, a laptop or another Android phone. The page
looks and plays like the app, and there is nothing to install.

1. Host a game and tap **Invite by link or QR code** in the lobby. This lets browsers into this game; it is off until you do.
2. Friends point their camera at the QR code, or you send them the link with **Share link**.
3. They type a name, and appear in your lobby with a small globe next to it.

<p>
  <img src="docs/screenshots/invite-sheet.png" width="24%" alt="The Invite by link or QR code sheet in the host's lobby, with a QR code, the link, Share and Copy">
  <img src="docs/screenshots/web-question.png" width="24%" alt="A question in a phone's web browser, with the same four answer tiles as the app">
  <img src="docs/screenshots/web-answer.png" width="24%" alt="The answer in the browser: correct, the points gained and the explanation">
</p>

- It works in options 1, 2, 4 and 5 above. A browser can't join over Bluetooth: with no network around, turn on the phone's
  hotspot. The link only opens for friends on the same Wi-Fi or hotspot, in your Tailscale network, or anywhere if the game runs on a
  room server.
- If your phone is on several networks, the sheet has a code for each.
- If a friend's browser reloads or loses its connection, it goes back to the same seat with the same points.
- Anyone who has the link can join while the switch **Play in a browser** is on. Turning it off sends browser players away; people with
  the app stay.
- A browser can only be a guest. Hosting, making or keeping themes, and flagging a question need the app. The page makes no sound.
- On Wi-Fi the page's address starts with `http://`, so a browser may warn that it is not secure. The connection is indeed not
  encrypted, as with the app; play on networks you trust.

This has been tested in Chromium on a computer, not yet on an iPhone. How it works, and what keeps other websites out, is in
[docs/WEB.md](docs/WEB.md).

### Show the game on a TV

<p align="center">
  <img src="docs/screenshots/show-on-tv.png" width="21%" alt="The Show on a TV sheet in the lobby, with the address for a web browser">
  <img src="docs/screenshots/tv-question.png" width="75%" alt="The TV page: a question in large type, the clock, four answers and who has answered">
</p>

The host can put the game on a big screen for the whole room: the lobby with its code, each question with
its clock and who has answered, then the answer, the scores and the podium. It never shows what anyone
picked before the answer is up, the host included. Everyone still answers on their own phone.

Tap **Show on a TV** in the lobby, or the TV button at the top during a game. There are two ways, and both can
be on at once: Chromecast, and any web browser.

#### Chromecast

For a Chromecast, a Google TV or Android TV, or a TV with Chromecast built in. There is nothing to install on the TV.

1. Put the TV and the host's phone on the same Wi-Fi.
2. Host a game and tap **Show on a TV** in the lobby.
3. Under **Chromecast or Google TV**, tap your TV's name. The TV opens the game by itself and shows the lobby
   with the room code.
4. Start the game. Friends join and answer on their phones as usual.
5. To stop, tap the TV button again and choose **Stop casting**.

If your TV is not in the list:

- Check that it is switched on and on the same Wi-Fi as the phone. A guest network often keeps devices apart.
- A VPN on the phone can hide the devices on your Wi-Fi. Turn it off while you cast.
- Restart the TV, then open **Show on a TV** again.
- Only TVs with Chromecast built in appear. For any other TV, use the web browser below.

Casting needs Google Play services on the host's phone, and Google's Cast software sends Google usage data of
its own. Guests need nothing extra.

#### Any web browser

For a smart TV with a browser, or a laptop on HDMI.

1. In **Show on a TV**, switch on **Any web browser**.
2. Open the address it shows in the browser on the TV or laptop.
3. Type the room code. Up to four screens can watch.

#### Good to know

- With [Read questions aloud](#reading-questions-aloud) switched on, the TV speaks the questions too: always
  on a Chromecast, and in a browser once somebody has pressed **Turn on sound** on the page.
- The TV has to be on the same Wi-Fi as the host's phone. The exception is the web page of a game on a
  room server, which opens anywhere.
- Keep the app open while you play: with the app in the background, Android may pause the game and the TV with it.

### Without Wi-Fi: Bluetooth details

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

Use the `https://` address. A public name typed without one, such as `my-server.example.com`, is connected to with
encryption as well. If your server has none (say, through a port forwarded on your router), type `ws://` in front of the
address, for example `ws://my-server.example.com:47600`; the connection is then not encrypted, which the app points out
below the address. A bare public IP address is never encrypted, and the app says so too.

| Setting (environment variable) | Default | What it does |
|---|---|---|
| `PORT` | `47600` | Port to listen on. If it is busy the next nine are tried. |
| `MAX_ROOMS` | `100` | How many games may run at once. |
| `PUBLIC_HOST` | none | The public name of your server, such as `trivia.example.com`; several with commas between them. [Playing in a browser](#play-from-an-iphone-or-any-browser) and the [TV page](#show-the-game-on-a-tv) only work under names the server knows. IP addresses, `*.ts.net` and local names such as `my-pc` or `my-pc.local` always work, so with Tailscale Funnel you don't need this. With a domain of your own you do, for example behind a Cloudflare Tunnel. Playing with the app works either way. |
| `TRUSTED_PROXY` | `false` | Set it to `true` if every connection comes through a tunnel or proxy that adds the visitor's address to `X-Forwarded-For`, as Tailscale Funnel and Cloudflare Tunnel do. The limits below then also apply to each visitor. |

With Funnel, for example, let only the tunnel reach the port and switch the limits per visitor on:

```sh
docker run -d --restart unless-stopped -p 127.0.0.1:47600:47600 -e TRUSTED_PROXY=true traveling-trivia-server
```

Leave `TRUSTED_PROXY` off if the port can be reached in any other way: anyone could then make up an address.

The server has no accounts. A room code is all it takes to join a game, so share the address only with
people you want to play with. To keep strangers from spoiling it for everyone, the server limits:

- **Opening rooms:** ten at once and then six a minute, on a server of 100 rooms. With `TRUSTED_PROXY`, each visitor can have
  five rooms open.
- **Unused rooms:** a room nobody joins closes after an hour, or after ten minutes when the server is half full. A room
  where nothing happens closes after three hours, or two if no game was started; sooner when the server is half full.
- **Guessing codes:** after 30 wrong codes in quick succession, everyone who is new gets a turn only every half second, so
  trying them all takes most of a day. Players who lose their connection get back in without waiting.
- **Web pages:** other websites cannot connect to it through a visitor's browser. Only the server's own pages can, and only to rooms
  whose host has allowed it.

These limits are for all visitors together unless `TRUSTED_PROXY` is on. Somebody determined can then still keep
newcomers out for as long as they keep trying, though not disturb games that are on.

## Reading questions aloud

<p align="center">
  <img src="docs/screenshots/settings-voice.png" width="30%" alt="The Voice section in Settings: reading aloud, saying the answer, choice of voice and speed">
</p>

When you host, your phone can be the quizmaster. Turn on **Read questions aloud** in the lobby, or with the speaking-head button
at the top during a game. It reads each question, and names the winner at the end. The answer choices are never read out.

- The clock starts when the voice has finished the question, at the same moment for everyone, so nobody loses speed bonus by
  listening and nobody answers over the voice. With reading aloud off, the game keeps its usual pace.
- It stays quiet while the clock runs and when the answer is shown. If you would like it to say the right answer, or read the
  explanation, switch those on in **Settings → Voice**.
- It uses the voice already on your phone: free, offline, and nothing is sent anywhere by this app. Pick another voice, try it out
  or change its speed in the same place.
- **A better voice**, if you want one: **Settings → Voice → Get the better voice** downloads eight American and British voices made by
  [Kokoro](https://huggingface.co/hexgrad/Kokoro-82M), a neural network that runs on your phone. It is about 180 MB, installs as a
  separate app (Traveling Trivia Voice, under the GPL-3.0) and needs no internet afterwards. It wants a 64-bit phone with at least 3 GB
  of memory, and a fairly fast one: press **Test voice** before a game, which tells you if it is too slow.
- Only the host's phone speaks, at its media volume. Music from other apps is turned down meanwhile. Connect a Bluetooth speaker
  to fill a room.
- If you are [showing the game on a TV](#show-the-game-on-a-tv), the voice comes out of the TV instead: always on a
  Chromecast, and in a web browser once somebody has pressed **Turn on sound** on the page.
- It goes quiet while you are on a call or in another app, and the game carries on.
- Friends on older versions of the app can join as usual. On a room server that has not been updated, the clock does not wait.

## Keeping a friend's themes

If the host plays with themes they made, or questions they added to a bundled one, friends in the room can
tap **Save** in the lobby or on the final scores to keep them for good, play them offline and pass them on in
their own games. The host can turn this off with **Let friends keep my themes** in the lobby. A theme can't be
saved while a game is on, since it holds the answers.

<p align="center">
  <img src="docs/screenshots/tablet-lobby.png" width="70%" alt="A guest's lobby offering to save the host's theme">
</p>

## Make your own themes

A theme can be a plain text file: questions, answers and three wrong answers each. Write one by hand or let any AI chat
write it, then add it with **Themes → +**, from a link (one file, or a GitHub or GitLab project to choose from), from a
file or as pasted text. [How to write a theme](docs/MAKE_A_THEME.md) has the format and a prompt to copy.

## Two editions

The app is built in two editions from the same code. They can be installed side by side, and play in each other's games.

| | From this repository's releases | From Google Play (being prepared) |
|---|---|---|
| Package | `io.github.huh12312.travelingtrivia` | `org.thebrutus.travelingtrivia` |
| Themes in the app | all 69 | the 34 that are not about a franchise or a band |
| Updates | by the app itself, from the Releases page | by Google Play |
| Writing questions with AI | in the app, with your own API key | with any AI chat, by copying the prompt and pasting the reply |
| Better voice | fetched by the app | a separate app on Google Play |
| Reporting flagged questions | an issue here | an email |

Everything in this README is about the first one. How the two are kept apart is in [docs/DESIGN.md](docs/DESIGN.md#8-two-editions).

## Creating themes with AI

In **Settings → AI question writer**, choose Claude, OpenAI or OpenRouter and paste an API key. Then use
**+ → Make one with AI** on the theme picker, or **Add questions with AI** on an existing theme.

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
./gradlew :app:assembleFullDebug      # debug APK in app/build/outputs/apk/full/debug
./gradlew :app:assemblePlayDebug      # the edition for Google Play, in app/build/outputs/apk/play/debug
./gradlew :core:test :llm:test :app:testFullDebugUnitTest :app:testPlayDebugUnitTest   # engine, networking, AI and app tests
python3 tools/validate_packs.py       # check the question packs
```

Pushing a tag such as `v0.2.0` makes GitHub Actions build a signed APK and attach it to a release.
Signing needs the `TT_KEYSTORE_BASE64`, `TT_KEYSTORE_PASSWORD`, `TT_KEY_ALIAS` and `TT_KEY_PASSWORD`
repository secrets; without them CI still builds an unsigned APK. Every build also makes the bundle for Google Play
(`:app:bundlePlayRelease`), as the workflow artifact `TravelingTrivia-play-bundle`; it is never attached to a release.

The [voice pack](docs/VOICE.md#the-better-voice) is built by `./gradlew :voicepack:assembleDebug`, which first downloads some 400 MB. It has
releases of its own, from tags such as `voice-v1.0.0`.

## Project layout

| Path | What it is |
|---|---|
| `app/` | The Android app (Kotlin, Jetpack Compose, Material 3). `src/full` and `src/play` hold what only one of the [editions](#two-editions) has. |
| `core/` | Pure-Kotlin game rules, the room engine, the embedded WebSocket room server and client. |
| `llm/` | Question generation through Claude, OpenAI and OpenRouter. Not in the edition for Google Play. |
| `server/` | A small launcher and Dockerfile that run the room server on its own. |
| `voicepack/` | The optional better voice: a separate Android app, under the GPL-3.0. |
| `content/packs/` | The question packs that both editions come with, listed in `content/play-packs.txt`. Format: [`content/SCHEMA.md`](content/SCHEMA.md). |
| `content/more/packs/` | The question packs that are not in the edition for Google Play. |
| `web/` | The project's web pages, with the Chromecast receiver. `web/assemble.sh` puts the site together, and makes the guide to writing a theme from `docs/MAKE_A_THEME.md`. |
| `docs/TV.md` | How the TV view and Chromecast work. |
| `docs/WEB.md` | How playing in a browser works, and who may connect. |
| `docs/DESIGN.md` | The visual and interaction design reference. |
| `docs/VOICE.md` | How questions are read aloud, and how to add another voice, and the voice pack. |
| `tools/validate_packs.py` | Structural checks for question packs. |
| `tools/make_sounds.py` | Synthesises the app's sound effects from scratch. |
| `tools/make_logo.sh` | Makes the launcher icons and every other size of the logo from `docs/brand/traveling-trivia-logo.png` (needs ImageMagick). |

## Adding or fixing questions

Packs are plain JSON; `category` says which heading a theme is listed under. Edit a file in `content/packs/` or `content/more/packs/`, run `python3 tools/validate_packs.py`, and open
a pull request. Corrections to wrong or ambiguous questions are especially welcome; please cite a
source.

Found a problem while playing? Flag the question in the app, then use **Settings → Flagged questions**
to share the report or open an issue here with the details filled in.

## Fonts and sounds

The app bundles Oxanium and Atkinson Hyperlegible Next, both under the SIL Open Font License. Their
licence texts are in [`licenses/`](licenses/). The sound effects are generated by
`tools/make_sounds.py`; none are sampled from anywhere.

## Licence

Traveling Trivia is open source under the [Apache License 2.0](LICENSE). You may use, change and
redistribute the app, the room server and the question packs, including in your own projects.

In return you must acknowledge where it came from: keep the [`NOTICE`](NOTICE) file and the copyright
and licence notices, show the NOTICE text wherever your product lists its credits, and say which files
you changed.

**The optional voice pack is the exception.** Everything in [`voicepack/`](voicepack/) is a separate program under the
[GNU General Public License 3.0](voicepack/LICENSE), because it includes espeak-ng. The app doesn't contain any of it and works
without it; they only talk through Android's text-to-speech interface.

The licence covers this project's own code and questions. It gives no rights in the franchise names
used as themes, which belong to their owners.
