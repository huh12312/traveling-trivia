# TV view

A big-screen, read-only picture of a hosted game for everyone in the room: the lobby with its code, the question and its
countdown, who has answered, then the answer, the scores and the podium. The host plays on their phone as usual.

One web page draws it, and frames reach that page in one of two ways:

- **Any browser on the network:** the room server serves the page at `/tv?code=BCDF` and feeds it over a WebSocket.
- **Chromecast** (built, not yet tried on a real one): the host's app passes the same frames to the same page over a Cast
  channel. See [Chromecast](#chromecast).

The host finds both under **Show on a TV**, in the lobby, during the game and on the final scores.

## The rule

Until the reveal, nothing sent to a TV says anything about the answer: not the correct one, its aliases or the
explanation, nor what anyone has picked or whether it is right, the host included. A frame has no field for a pick, only
`answered`. `TvFramesTest` checks every frame of a game for it, and that the frames are the same, byte for byte, whatever people pick.

After the reveal a TV shows what the phones show, with one exception: what each player *typed* is left out. Phones list
it, but a wrong guess on the living-room wall is another matter.

Options are in the same order for every player, so the TV's A to D are the phones' A to D.

## Frames

`core/.../tv/TvFrame.kt` has every field. Messages are JSON with a `type`:

| Message | Meaning |
|---|---|
| `{"type":"frame","frame":{…}}` | The whole picture. It replaces what was showing. |
| `{"type":"clip",…}` | A piece of a sound to play. See [Sound](#sound). |
| `{"type":"stopClip"}` | Stop the sound, and forget any that is still coming. |
| `{"type":"closed","reason":"…","message":"…"}` | The last message. Reasons: `ENDED`, `OFF`, `FULL`, `UNKNOWN_ROOM`. |

| Phase | What a frame has, besides `phase`, `roomCode`, `joinAddresses`, `game` and `players` |
|---|---|
| `LOBBY` | Nothing more; `game` is what the host is lining up |
| `QUESTION` | `question`, with `leadInMs` above 0 and no options until the clock starts |
| `REVEAL` | `question`, `reveal`, and a `result` per player who took part |
| `FINISHED` | `results`, with the awards. The podium follows from each player's `rank` |

- **Complete, not incremental.** Any frame can follow any other or come twice, so a TV that connects halfway is right at once.
- **Clocks are durations** as of the moment a frame arrives, to be anchored to a local monotonic clock, as in the players'
  protocol. `shownMs` says how long a reveal or the results have been up, so a late TV does not play them from the start.
- **Size:** a full room takes about 4 KB. Texts are cut to a maximum length, so that no question can take a frame near
  the 64 KB of a Cast message.
- `TvFrames` makes them out of `RoomSnapshot`s and is the only place that does, on the server and in the app alike.
- Avatar colours and awards follow the app's rules, for now in a second copy (`TvLooks`, `TvAwards`): change both.

## Connections

- `GET /tv?code=BCDF` is the page: static files from `core/src/main/resources/tvpage`, no build step. It loads nothing from
  elsewhere, and its Content-Security-Policy would not let it.
- `/tv/ws?code=BCDF` is a WebSocket on which the server does the talking. All it listens for is `{"type":"sound","on":true}`,
  by which a TV says whether it can play sound; the rest is thrown away. A slow TV skips frames
  rather than falling behind. The current frame is repeated every 5 seconds, so that silence means the server is gone.
- The host switches it on per room with `{"type":"tvView","on":true}`. It is off in a new room, and switching it off
  disconnects every TV. Snapshots carry the state as `tvView`.
- At most 4 TVs per room. They take no seat, do not keep a room open and are counted apart from the players' connections.
- The protocol version stays 2. Older servers ignore the command, and send no `tvView`, by which an app can tell. Older apps
  ignore the field, and get no message they do not know: TVs have their own endpoint and message types.

- Only the page itself may connect to `/tv/ws`: a WebSocket with the `Origin` of another site gets a 403. So does any request, for the
  page too, whose `Host` is a name that somebody on the internet could have pointed here (DNS rebinding). IP addresses, `*.ts.net` and
  local names are fine; a room server with a public name of its own needs `PUBLIC_HOST` (README). `WebGuard` has the rules. The
  Cast receiver never connects to a room server, so none of this concerns it. [Playing in a browser](WEB.md) has stricter ones.
- After many wrong codes in a short time a TV may have to wait for its turn, or is hung up on without a message. The page tries again by itself.

As for joining, the code is all it takes to watch, and on plain `http` anyone on the same network could listen in.

## In the app

On `GameSession`: `setTvView(on)`, `RoomSnapshot.tvView` (null: this server cannot) and `tvMessages()`. The address to show
is `HostedGame.tvUrls()` or, for a game on a room server, `Net.tvUrl(address, roomCode)`.

`TriviaApp.tv` (`app/.../tv/TvShow.kt`) holds the Chromecast side and lives as long as the app. The sheet and its buttons are in
`ui/multiplayer/TvUi.kt`.

## Chromecast

- **Ids:** application `6BB5AB5B`, namespace `urn:x-cast:io.github.huh12312.travelingtrivia`. They are in `CastChannel` in the
  app and in `web/cast/`; `CastTvTest` checks that they agree. The receiver is published in the Google Cast console
  (listing off, video only), so any Cast device opens it.
- **Sender:** `CastTv` decides what is sent and when, against the small `CastRadio` interface. `GmsCast` is the only class
  that touches the Cast SDK, which is not loaded until the sheet is first opened. It needs neither `setTvView` nor a new
  server, as the frames come from the host's own snapshots.
- **Choosing a TV:** the app lists `MediaRouter` routes itself and calls `route.select()`. The SDK's own dialog does no more
  than that, and needs an AppCompat activity.
- **Permissions:** none beyond those the app has. Once it targets Android 17 (API 37), finding devices on the local network
  will need `ACCESS_LOCAL_NETWORK`, asked for at run time.

| What happens | What follows |
|---|---|
| Connected, or connected again | The whole picture at once, then every change, repeated every 5 seconds |
| The phone loses Wi-Fi for a moment | "Reconnecting" on the phone; the TV keeps its picture and says it is waiting |
| Stopped from the TV, or something else is cast to it | The app shows it as disconnected. The game goes on |
| The host ends or leaves the game | "This game has ended" for 4 seconds, then the page closes. A new game within that time takes over |
| The app is in the background | As for the players: it works for as long as Android lets the app run. An emulator froze it after about a minute; the game and the TV then wait until the host is back |
| The app is gone | The TV says it is waiting, and closes the page after 10 minutes of silence |

### The receiver page

The registered address is `https://huh12312.github.io/traveling-trivia/cast/`. `web/cast/` holds only `index.html` and the
transport, `cast.js`. `web/assemble.sh <folder>` puts the site together from `web/` and the page's own files in
`core/src/main/resources/tvpage`, so there is one copy of the drawing code. `.github/workflows/pages.yml` runs it when either changes.

- `render.js` neither knows nor cares where messages come from. Its first comment lists what a transport may call.
- The Cast receiver SDK, from `www.gstatic.com`, is all it loads from elsewhere. Its Content-Security-Policy, in a `<meta>`,
  allows that and the local socket the SDK talks to.
- The hosted page can be older or newer than the app that talks to it: only ever add fields and message types, and never
  change what one means. It ignores what it does not know.

## Sound

The app can play a short clip on every TV that shows the game. It only carries sound; it makes none. The voice that reads
questions aloud is its one user: `TvClipOutput` in the app's `voice` package (docs/VOICE.md).

```kotlin
container.tv.audio.ready                        // StateFlow<Boolean>: a TV that can play sound is attached
container.tv.audio.play(TvClip(id, mime, bytes, questionIndex = 3))  // suspend; true once a TV has all of it
container.tv.audio.stop()
```

- **`play` returns when a TV has the clip,** not when it has finished playing. Cancelling stops the waiting, not the sound.
- **`questionIndex`** (from 0) ties it to a question. Sent early it waits for that question, sent late it is dropped, and it
  stops at the reveal. Without one it plays at once. A new clip replaces the last.
- **Formats:** whatever the TV's browser plays; WAV, AAC and Opus should do. Only WAV has been tried. At most 2 MB, about 43 seconds of
  24 kHz mono WAV.
- **On the way** it is cut into pieces of 36,000 bytes, as base64 in JSON, to stay under Cast's 64 KB per message. Frames go
  first, so a clip never holds up the picture. The page puts it together and plays it from a Blob, at 80% volume. Nothing is
  fetched: an HTTPS page may not load sound from the phone's plain `http` address.
- **Browsers** do not play sound before somebody touches the page. It has a "Turn on sound" button, which the
  OK button of a remote presses too. Until then that browser does not count as `ready`. A Chromecast needs no touch.
- **A game on a room server** has sound on a Chromecast only, not in browsers: the clip is on the host's phone, and the room
  server has no way to take it yet.
